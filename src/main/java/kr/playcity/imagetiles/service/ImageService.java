package kr.playcity.imagetiles.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import kr.playcity.imagetiles.compat.BukkitCompatibility;
import kr.playcity.imagetiles.config.PluginSettings;
import kr.playcity.imagetiles.core.FitMode;
import kr.playcity.imagetiles.core.ImageNames;
import kr.playcity.imagetiles.core.SourceFiles;
import kr.playcity.imagetiles.display.VirtualMapIdAllocator;
import kr.playcity.imagetiles.image.ImageProcessor;
import kr.playcity.imagetiles.image.ImportedSource;
import kr.playcity.imagetiles.image.ProcessedImage;
import kr.playcity.imagetiles.image.RemoteImageImporter;
import kr.playcity.imagetiles.image.UrlImportPolicy;
import kr.playcity.imagetiles.model.ImageRecord;
import kr.playcity.imagetiles.model.ImageSourceType;
import kr.playcity.imagetiles.storage.ImageRegistry;
import kr.playcity.imagetiles.storage.TileCache;
import kr.playcity.imagetiles.storage.YamlImageStore;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public final class ImageService {
    private final JavaPlugin plugin;
    private final PluginSettings settings;
    private final BukkitCompatibility compatibility;
    private final VirtualMapIdAllocator virtualMapIds;
    private final ImageRegistry registry;
    private final YamlImageStore store;
    private final TileCache cache;
    private final ImageProcessor processor;
    private final Path imageDirectory;
    private final RemoteImageImporter remoteImporter;
    private final ThreadPoolExecutor worker;
    private final Set<String> reservedNames;
    private final Map<String, Integer> pendingCacheReferences;
    private final Map<String, Integer> pendingImportReferences;
    private final Set<String> readyImages;
    private final Map<String, List<byte[]>> readyCacheTiles;
    private final AtomicBoolean accepting;
    private Map<String, ImageRecord> persistedRecords;

    public ImageService(
            JavaPlugin plugin,
            PluginSettings settings,
            BukkitCompatibility compatibility,
            VirtualMapIdAllocator virtualMapIds,
            ImageRegistry registry,
            YamlImageStore store,
            TileCache cache,
            Path imageDirectory,
            Path importDirectory
    ) {
        this.plugin = plugin;
        this.settings = settings;
        this.compatibility = compatibility;
        this.virtualMapIds = virtualMapIds;
        this.registry = registry;
        this.store = store;
        this.cache = cache;
        this.processor = new ImageProcessor();
        this.imageDirectory = imageDirectory.toAbsolutePath().normalize();
        this.remoteImporter = new RemoteImageImporter(
                importDirectory,
                settings.isAllowHttpImports(),
                settings.getMaxUrlLength(),
                settings.getMaxFileBytes(),
                settings.getMaxRedirects(),
                settings.getConnectTimeoutMillis(),
                settings.getReadTimeoutMillis(),
                settings.getTotalTimeoutMillis()
        );
        this.reservedNames = ConcurrentHashMap.newKeySet();
        this.pendingCacheReferences = new HashMap<String, Integer>();
        this.pendingImportReferences = new HashMap<String, Integer>();
        this.readyImages = ConcurrentHashMap.newKeySet();
        this.readyCacheTiles = new ConcurrentHashMap<String, List<byte[]>>();
        this.accepting = new AtomicBoolean(true);
        this.persistedRecords = registry.snapshot();
        this.worker = new ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<Runnable>(settings.getWorkerQueueSize()),
                new ImageThreadFactory(plugin),
                new ThreadPoolExecutor.AbortPolicy()
        );
    }

    public void start() throws IOException {
        Files.createDirectories(imageDirectory);
        remoteImporter.start();
        try {
            worker.execute(new Runnable() {
                @Override
                public void run() {
                    restoreRegisteredImages();
                }
            });
        } catch (RejectedExecutionException exception) {
            plugin.getLogger().log(Level.SEVERE, "Unable to queue ImageTiles cache restoration", exception);
        }
    }

    public Submission create(CreateRequest request, CreateCallback callback) {
        if (!accepting.get()) {
            return Submission.DISABLED;
        }
        String key = ImageNames.key(request.getName());
        if (registry.contains(request.getName()) || !reservedNames.add(key)) {
            return Submission.DUPLICATE;
        }
        try {
            worker.execute(new Runnable() {
                @Override
                public void run() {
                    processCreate(request, callback);
                }
            });
            return Submission.ACCEPTED;
        } catch (RejectedExecutionException exception) {
            reservedNames.remove(key);
            return Submission.QUEUE_FULL;
        }
    }

    public Submission delete(final ImageRecord record, final DeleteCallback callback) {
        if (!accepting.get()) {
            return Submission.DISABLED;
        }
        if (!reservedNames.add(record.getKey())) {
            return Submission.DUPLICATE;
        }
        try {
            worker.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        Map<String, ImageRecord> candidate = new LinkedHashMap<String, ImageRecord>(persistedRecords);
                        candidate.remove(record.getKey());
                        store.save(candidate);
                        persistedRecords = candidate;
                        pruneMemoryCache(candidate);
                        pruneDiskCache(candidate);
                        pruneImportedSources(candidate);
                        final Map<String, ImageRecord> committed = new LinkedHashMap<String, ImageRecord>(candidate);
                        runSync(new Runnable() {
                            @Override
                            public void run() {
                                registry.replace(committed);
                                readyImages.remove(record.getKey());
                                // Keep the virtual IDs reserved until shutdown. Connected
                                // clients may still cache their former pixel payloads.
                                reservedNames.remove(record.getKey());
                                callback.success();
                            }
                        });
                    } catch (IOException exception) {
                        plugin.getLogger().log(Level.SEVERE, "Failed to persist image deletion: " + record.getName(), exception);
                        failDelete(record.getKey(), callback);
                    }
                }
            });
            return Submission.ACCEPTED;
        } catch (RejectedExecutionException exception) {
            reservedNames.remove(record.getKey());
            return Submission.QUEUE_FULL;
        }
    }

    public void shutdown() {
        if (accepting.compareAndSet(true, false)) {
            worker.shutdownNow();
            reservedNames.clear();
            clearPendingCaches();
            clearPendingImports();
            readyImages.clear();
            readyCacheTiles.clear();
        }
    }

    public boolean isReady(ImageRecord record) {
        return readyImages.contains(record.getKey());
    }

    public boolean isBusy(ImageRecord record) {
        return reservedNames.contains(record.getKey());
    }

    /** Returns read-only tile references. Pixel arrays must never be mutated. */
    public List<byte[]> getTiles(ImageRecord record) {
        List<byte[]> tiles = readyCacheTiles.get(record.getCacheFile());
        return tiles == null ? Collections.<byte[]>emptyList() : tiles;
    }

    public ImageRegistry getRegistry() {
        return registry;
    }

    public BukkitCompatibility getCompatibility() {
        return compatibility;
    }

    /** Installs an already-persisted migration result on the primary server thread. */
    public void installMigratedRecords(
            Map<String, ImageRecord> records,
            Map<String, List<byte[]>> tilesByCacheFile
    ) {
        Map<String, ImageRecord> committed = new LinkedHashMap<String, ImageRecord>(records);
        persistedRecords = committed;
        registry.replace(committed);
        for (ImageRecord record : committed.values()) {
            List<byte[]> tiles = tilesByCacheFile.get(record.getCacheFile());
            if (tiles == null) {
                throw new IllegalArgumentException("migration pixels are missing for " + record.getName());
            }
            shareTiles(record.getCacheFile(), tiles);
            readyImages.add(record.getKey());
        }
    }

    private void restoreRegisteredImages() {
        try {
            for (ImageRecord savedRecord : registry.list()) {
                if (!accepting.get() || Thread.currentThread().isInterrupted()) {
                    return;
                }
                try {
                    final RestoredImage restored = restoreOrRebuild(savedRecord);
                    final ImageRecord record = restored.record;
                    if (restored.changed) {
                        Map<String, ImageRecord> candidate = new LinkedHashMap<String, ImageRecord>(persistedRecords);
                        candidate.put(record.getKey(), record);
                        store.save(candidate);
                        persistedRecords = candidate;
                        final Map<String, ImageRecord> committed = new LinkedHashMap<String, ImageRecord>(candidate);
                        runSync(new Runnable() {
                            @Override
                            public void run() {
                                registry.replace(committed);
                            }
                        });
                    }
                    shareTiles(record.getCacheFile(), restored.tiles);
                    runSync(new Runnable() {
                        @Override
                        public void run() {
                            readyImages.add(record.getKey());
                        }
                    });
                } catch (IOException exception) {
                    plugin.getLogger().log(
                            Level.WARNING,
                            "Image cache is unavailable for " + savedRecord.getName() + "; the image remains registered but not ready",
                            exception
                    );
                } catch (RuntimeException exception) {
                    plugin.getLogger().log(
                            Level.WARNING,
                            "Image restoration failed for " + savedRecord.getName() + "; the image remains registered but not ready",
                            exception
                    );
                }
            }
        } finally {
            pruneMemoryCache(persistedRecords);
            pruneDiskCache(persistedRecords);
            pruneImportedSources(persistedRecords);
        }
    }

    private RestoredImage restoreOrRebuild(ImageRecord record) throws IOException {
        if (record.getSourceType() == ImageSourceType.LEGACY) {
            try {
                TileCache.CachedTiles cached = cache.read(record.getCacheFile(), record.getGrid());
                if (cached.isCurrentFormat()) {
                    return new RestoredImage(record, cached.getTiles(), false);
                }
                String compactedCacheFile = cache.write(record.getGrid(), cached.getTiles());
                return new RestoredImage(
                        copyWithCache(record, compactedCacheFile, record.getSourceSha256(), record.getPaletteKey()),
                        cached.getTiles(),
                        true
                );
            } catch (IOException exception) {
                throw new IOException(
                        "migrated Images cache is missing or corrupt; restore the ImageTiles backup "
                                + "or run the CustomImages migration again",
                        exception
                );
            }
        }
        boolean paletteChanged = !compatibility.getPaletteKey().equals(record.getPaletteKey());
        if (!paletteChanged) {
            List<byte[]> shared = readyCacheTiles.get(record.getCacheFile());
            if (shared != null) {
                return new RestoredImage(record, shared, false);
            }
            try {
                TileCache.CachedTiles cached = cache.read(record.getCacheFile(), record.getGrid());
                if (cached.isCurrentFormat()) {
                    return new RestoredImage(record, cached.getTiles(), false);
                }
                String compactedCacheFile = cache.write(record.getGrid(), cached.getTiles());
                ImageRecord compacted = copyWithCache(
                        record,
                        compactedCacheFile,
                        record.getSourceSha256(),
                        record.getPaletteKey()
                );
                plugin.getLogger().info("Compacted legacy tile cache for " + record.getName());
                return new RestoredImage(compacted, cached.getTiles(), true);
            } catch (IOException exception) {
                plugin.getLogger().info("Rebuilding missing or invalid cache for " + record.getName());
            }
        } else {
            plugin.getLogger().info("Rebuilding map palette cache for " + record.getName()
                    + " (" + record.getPaletteKey() + " -> " + compatibility.getPaletteKey() + ")");
        }

        Path source = resolveStoredSource(record);
        ProcessedImage processed = processor.process(
                source,
                Integer.valueOf(record.getGrid().getColumns()),
                Integer.valueOf(record.getGrid().getRows()),
                record.getFitMode(),
                settings,
                compatibility.getPaletteKey()
        );
        String cacheFile = cache.write(processed.getGrid(), processed.getTiles());
        ImageRecord updated = copyWithCache(
                record,
                cacheFile,
                processed.getSourceSha256(),
                compatibility.getPaletteKey()
        );
        return new RestoredImage(updated, processed.getTiles(), true);
    }

    private void processCreate(final CreateRequest request, final CreateCallback callback) {
        final String key = ImageNames.key(request.getName());
        PreparedSource prepared = null;
        try {
            prepared = prepareSource(request.getSource());
            final ProcessedImage processed = processor.process(
                    prepared.path,
                    request.getWidth(),
                    request.getHeight(),
                    request.getFitMode(),
                    settings,
                    compatibility.getPaletteKey()
            );
            final String cacheFile = cache.write(processed.getGrid(), processed.getTiles());
            retainPendingCache(cacheFile);
            final PreparedSource committedSource = prepared;
            runSync(new Runnable() {
                @Override
                public void run() {
                    allocateVirtualMapIds(request, committedSource, processed, cacheFile, callback);
                }
            });
        } catch (IllegalArgumentException exception) {
            abandonPreparedSourceOnWorker(prepared);
            failCreate(key, callback, Failure.GENERATION, safeReason(exception));
        } catch (IOException exception) {
            abandonPreparedSourceOnWorker(prepared);
            failCreate(key, callback, Failure.GENERATION, safeReason(exception));
        } catch (RuntimeException exception) {
            abandonPreparedSourceOnWorker(prepared);
            plugin.getLogger().log(Level.SEVERE, "Unexpected image processing failure for " + request.getName(), exception);
            failCreate(key, callback, Failure.INTERNAL, "internal processing error");
        }
    }

    private void allocateVirtualMapIds(
            final CreateRequest request,
            final PreparedSource source,
            final ProcessedImage processed,
            final String cacheFile,
            final CreateCallback callback
    ) {
        final String key = ImageNames.key(request.getName());
        if (!accepting.get() || registry.contains(request.getName())) {
            reservedNames.remove(key);
            abandonGeneratedArtifacts(cacheFile, source);
            callback.failure(Failure.DISABLED, "plugin is stopping or the name is no longer available");
            return;
        }
        final List<Integer> ids;
        try {
            ids = virtualMapIds.allocate(processed.getGrid().getTileCount());
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.SEVERE, "Unable to allocate virtual map IDs for " + request.getName(), exception);
            reservedNames.remove(key);
            abandonGeneratedArtifacts(cacheFile, source);
            callback.failure(Failure.INTERNAL, "virtual map allocation failed");
            return;
        }

        final ImageRecord record = new ImageRecord(
                request.getName(),
                source.displaySource,
                source.type,
                source.fileName,
                processed.getGrid(),
                processed.getFitMode(),
                ids,
                true,
                cacheFile,
                processed.getSourceSha256(),
                compatibility.getPaletteKey(),
                request.getCreator(),
                System.currentTimeMillis()
        );
        try {
            worker.execute(new Runnable() {
                @Override
                public void run() {
                    persistCreate(record, processed.getTiles(), callback);
                }
            });
        } catch (RejectedExecutionException exception) {
            virtualMapIds.release(ids);
            reservedNames.remove(key);
            abandonGeneratedArtifacts(cacheFile, source);
            callback.failure(Failure.PERSISTENCE, "persistence queue is full");
        }
    }

    private void persistCreate(
            final ImageRecord record,
            final List<byte[]> tiles,
            final CreateCallback callback
    ) {
        try {
            Map<String, ImageRecord> candidate = new LinkedHashMap<String, ImageRecord>(persistedRecords);
            candidate.put(record.getKey(), record);
            store.save(candidate);
            persistedRecords = candidate;
            releasePendingCache(record.getCacheFile());
            releasePendingImport(record);
            shareTiles(record.getCacheFile(), tiles);
            pruneDiskCache(candidate);
            pruneImportedSources(candidate);
            final Map<String, ImageRecord> committed = new LinkedHashMap<String, ImageRecord>(candidate);
            runSync(new Runnable() {
                @Override
                public void run() {
                    registry.replace(committed);
                    readyImages.add(record.getKey());
                    reservedNames.remove(record.getKey());
                    callback.success(record);
                }
            });
        } catch (IOException exception) {
            virtualMapIds.release(record);
            releasePendingCache(record.getCacheFile());
            releasePendingImport(record);
            pruneDiskCache(persistedRecords);
            pruneImportedSources(persistedRecords);
            plugin.getLogger().log(Level.SEVERE, "Unable to persist image " + record.getName(), exception);
            failCreate(record.getKey(), callback, Failure.PERSISTENCE, "data file write failed");
        }
    }

    private void failCreate(
            final String key,
            final CreateCallback callback,
            final Failure failure,
            final String reason
    ) {
        runSync(new Runnable() {
            @Override
            public void run() {
                reservedNames.remove(key);
                callback.failure(failure, reason);
            }
        });
    }

    private void failDelete(final String key, final DeleteCallback callback) {
        runSync(new Runnable() {
            @Override
            public void run() {
                reservedNames.remove(key);
                callback.failure();
            }
        });
    }

    private void abandonGeneratedArtifacts(final String cacheFile, final PreparedSource source) {
        try {
            worker.execute(new Runnable() {
                @Override
                public void run() {
                    releasePendingCache(cacheFile);
                    releasePendingImport(source);
                    pruneDiskCache(persistedRecords);
                    pruneImportedSources(persistedRecords);
                }
            });
        } catch (RejectedExecutionException exception) {
            releasePendingCache(cacheFile);
            releasePendingImport(source);
            // A normal startup pass will prune the orphan if the worker is stopping.
        }
    }

    private List<byte[]> shareTiles(String cacheFile, List<byte[]> tiles) {
        List<byte[]> immutable = immutableTiles(tiles);
        List<byte[]> existing = readyCacheTiles.putIfAbsent(cacheFile, immutable);
        return existing == null ? immutable : existing;
    }

    private void pruneMemoryCache(Map<String, ImageRecord> records) {
        Set<String> retained = referencedCacheFiles(records);
        for (String cacheFile : new ArrayList<String>(readyCacheTiles.keySet())) {
            if (!retained.contains(cacheFile)) {
                readyCacheTiles.remove(cacheFile);
            }
        }
    }

    private void pruneDiskCache(Map<String, ImageRecord> records) {
        try {
            TileCache.PruneResult result = cache.prune(referencedCacheFiles(records));
            if (result.getDeletedFiles() > 0) {
                plugin.getLogger().info("Pruned " + result.getDeletedFiles()
                        + " unreferenced tile cache file(s), " + result.getDeletedBytes() + " bytes");
            }
        } catch (IOException exception) {
            plugin.getLogger().log(Level.WARNING, "Unable to prune unreferenced tile cache files", exception);
        }
    }

    private void pruneImportedSources(Map<String, ImageRecord> records) {
        try {
            RemoteImageImporter.PruneResult result = remoteImporter.prune(referencedImportFiles(records));
            if (result.getDeletedFiles() > 0) {
                plugin.getLogger().info("Pruned " + result.getDeletedFiles()
                        + " unreferenced imported image file(s), " + result.getDeletedBytes() + " bytes");
            }
        } catch (IOException exception) {
            plugin.getLogger().log(Level.WARNING, "Unable to prune unreferenced imported image files", exception);
        }
    }

    private Set<String> referencedCacheFiles(Map<String, ImageRecord> records) {
        Set<String> retained = new HashSet<String>();
        for (ImageRecord record : records.values()) {
            retained.add(record.getCacheFile());
        }
        retained.addAll(pendingCacheFileNames());
        return retained;
    }

    private synchronized void retainPendingCache(String cacheFile) {
        Integer count = pendingCacheReferences.get(cacheFile);
        pendingCacheReferences.put(cacheFile, Integer.valueOf(count == null ? 1 : count.intValue() + 1));
    }

    private synchronized void releasePendingCache(String cacheFile) {
        Integer count = pendingCacheReferences.get(cacheFile);
        if (count == null || count.intValue() <= 1) {
            pendingCacheReferences.remove(cacheFile);
        } else {
            pendingCacheReferences.put(cacheFile, Integer.valueOf(count.intValue() - 1));
        }
    }

    private synchronized Set<String> pendingCacheFileNames() {
        return new HashSet<String>(pendingCacheReferences.keySet());
    }

    private synchronized void clearPendingCaches() {
        pendingCacheReferences.clear();
    }

    private Set<String> referencedImportFiles(Map<String, ImageRecord> records) {
        Set<String> retained = new HashSet<String>();
        for (ImageRecord record : records.values()) {
            if (record.getSourceType() == ImageSourceType.IMPORTED) {
                retained.add(record.getSourceFile());
            }
        }
        retained.addAll(pendingImportFileNames());
        return retained;
    }

    private synchronized void retainPendingImport(String fileName) {
        Integer count = pendingImportReferences.get(fileName);
        pendingImportReferences.put(fileName, Integer.valueOf(count == null ? 1 : count.intValue() + 1));
    }

    private synchronized void releasePendingImport(ImageRecord record) {
        if (record.getSourceType() == ImageSourceType.IMPORTED) {
            releasePendingImport(record.getSourceFile());
        }
    }

    private synchronized void releasePendingImport(PreparedSource source) {
        if (source != null && source.type == ImageSourceType.IMPORTED) {
            releasePendingImport(source.fileName);
        }
    }

    private synchronized void releasePendingImport(String fileName) {
        Integer count = pendingImportReferences.get(fileName);
        if (count == null || count.intValue() <= 1) {
            pendingImportReferences.remove(fileName);
        } else {
            pendingImportReferences.put(fileName, Integer.valueOf(count.intValue() - 1));
        }
    }

    private synchronized Set<String> pendingImportFileNames() {
        return new HashSet<String>(pendingImportReferences.keySet());
    }

    private synchronized void clearPendingImports() {
        pendingImportReferences.clear();
    }

    private PreparedSource prepareSource(String requestedSource) throws IOException {
        if (UrlImportPolicy.isRemoteSource(requestedSource)) {
            if (!settings.isUrlImportsEnabled()) {
                throw new IOException("URL image imports are disabled");
            }
            ImportedSource imported = remoteImporter.importImage(requestedSource);
            retainPendingImport(imported.getFileName());
            return new PreparedSource(
                    imported.getPath(),
                    imported.getDisplaySource(),
                    ImageSourceType.IMPORTED,
                    imported.getFileName()
            );
        }
        if (UrlImportPolicy.hasUriScheme(requestedSource)) {
            throw new IOException("unsupported image URL scheme");
        }
        Path local = SourceFiles.resolveInside(imageDirectory, requestedSource);
        return new PreparedSource(local, requestedSource.trim(), ImageSourceType.LOCAL, requestedSource.trim());
    }

    private Path resolveStoredSource(ImageRecord record) throws IOException {
        if (record.getSourceType() == ImageSourceType.LEGACY) {
            throw new IOException("migrated Images records are restored only from their verified tile cache");
        }
        if (record.getSourceType() == ImageSourceType.IMPORTED) {
            return remoteImporter.resolve(record.getSourceFile());
        }
        try {
            return SourceFiles.resolveInside(imageDirectory, record.getSourceFile());
        } catch (IllegalArgumentException exception) {
            throw new IOException("stored local image path is invalid", exception);
        }
    }

    private void abandonPreparedSourceOnWorker(PreparedSource source) {
        releasePendingImport(source);
        pruneImportedSources(persistedRecords);
    }

    private static ImageRecord copyWithCache(
            ImageRecord record,
            String cacheFile,
            String sourceSha256,
            String paletteKey
    ) {
        return new ImageRecord(
                record.getName(),
                record.getSource(),
                record.getSourceType(),
                record.getSourceFile(),
                record.getGrid(),
                record.getFitMode(),
                record.getMapIds(),
                record.usesVirtualMapIds(),
                cacheFile,
                sourceSha256,
                paletteKey,
                record.getCreatedBy(),
                record.getCreatedAt()
        );
    }

    private void runSync(Runnable runnable) {
        if (accepting.get() && plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, runnable);
        }
    }

    private static String safeReason(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.trim().isEmpty() ? "image processing failed" : message;
    }

    private static List<byte[]> immutableTiles(List<byte[]> tiles) {
        return Collections.unmodifiableList(new ArrayList<byte[]>(tiles));
    }

    public enum Submission {
        ACCEPTED,
        DUPLICATE,
        QUEUE_FULL,
        DISABLED
    }

    public enum Failure {
        GENERATION,
        PERSISTENCE,
        INTERNAL,
        DISABLED
    }

    public interface CreateCallback {
        void success(ImageRecord record);

        void failure(Failure failure, String reason);
    }

    public interface DeleteCallback {
        void success();

        void failure();
    }

    public static final class CreateRequest {
        private final String name;
        private final String source;
        private final Integer width;
        private final Integer height;
        private final FitMode fitMode;
        private final String creator;

        public CreateRequest(
                String name,
                String source,
                Integer width,
                Integer height,
                FitMode fitMode,
                String creator
        ) {
            this.name = name;
            this.source = source;
            this.width = width;
            this.height = height;
            this.fitMode = fitMode;
            this.creator = creator;
        }

        public String getName() {
            return name;
        }

        public String getSource() {
            return source;
        }

        public Integer getWidth() {
            return width;
        }

        public Integer getHeight() {
            return height;
        }

        public FitMode getFitMode() {
            return fitMode;
        }

        public String getCreator() {
            return creator;
        }

    }

    private static final class ImageThreadFactory implements ThreadFactory {
        private final JavaPlugin plugin;
        private final AtomicInteger sequence;

        private ImageThreadFactory(JavaPlugin plugin) {
            this.plugin = plugin;
            this.sequence = new AtomicInteger();
        }

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "ImageTiles-Worker-" + sequence.incrementAndGet());
            thread.setDaemon(true);
            thread.setUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override
                public void uncaughtException(Thread failedThread, Throwable throwable) {
                    plugin.getLogger().log(Level.SEVERE, "Uncaught ImageTiles worker failure", throwable);
                }
            });
            return thread;
        }
    }

    private static final class RestoredImage {
        private final ImageRecord record;
        private final List<byte[]> tiles;
        private final boolean changed;

        private RestoredImage(ImageRecord record, List<byte[]> tiles, boolean changed) {
            this.record = record;
            this.tiles = tiles;
            this.changed = changed;
        }
    }

    private static final class PreparedSource {
        private final Path path;
        private final String displaySource;
        private final ImageSourceType type;
        private final String fileName;

        private PreparedSource(
                Path path,
                String displaySource,
                ImageSourceType type,
                String fileName
        ) {
            this.path = path;
            this.displaySource = displaySource;
            this.type = type;
            this.fileName = fileName;
        }
    }

}
