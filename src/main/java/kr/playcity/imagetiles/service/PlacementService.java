package kr.playcity.imagetiles.service;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import kr.playcity.imagetiles.model.PlacementRecord;
import kr.playcity.imagetiles.storage.PlacementRegistry;
import kr.playcity.imagetiles.storage.YamlPlacementStore;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/** Serializes placement persistence away from the server thread. */
public final class PlacementService {
    private final JavaPlugin plugin;
    private final PlacementRegistry registry;
    private final YamlPlacementStore store;
    private final ThreadPoolExecutor worker;
    private final Set<UUID> reservedIds;
    private final Set<UUID> pendingPlacements;
    private final ConcurrentMap<String, AtomicInteger> pendingImageCounts;
    private final AtomicBoolean accepting;
    private Map<UUID, PlacementRecord> persistedRecords;

    public PlacementService(
            JavaPlugin plugin,
            PlacementRegistry registry,
            YamlPlacementStore store,
            int queueSize
    ) {
        this.plugin = plugin;
        this.registry = registry;
        this.store = store;
        this.persistedRecords = registry.snapshot();
        this.reservedIds = ConcurrentHashMap.newKeySet();
        this.pendingPlacements = ConcurrentHashMap.newKeySet();
        this.pendingImageCounts = new ConcurrentHashMap<String, AtomicInteger>();
        this.accepting = new AtomicBoolean(true);
        this.worker = new ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<Runnable>(queueSize),
                new PlacementThreadFactory(plugin),
                new ThreadPoolExecutor.AbortPolicy()
        );
    }

    public Submission place(final PlacementRecord record, final Callback callback) {
        if (!accepting.get()) {
            return Submission.DISABLED;
        }
        if (!reservedIds.add(record.getId())) {
            return Submission.BUSY;
        }
        pendingPlacements.add(record.getId());
        incrementPendingImage(record.getImageKey());
        try {
            worker.execute(new Runnable() {
                @Override
                public void run() {
                    persistPlacement(record, callback);
                }
            });
            return Submission.ACCEPTED;
        } catch (RejectedExecutionException exception) {
            reservedIds.remove(record.getId());
            clearPendingPlacement(record);
            return Submission.QUEUE_FULL;
        }
    }

    public Submission remove(final PlacementRecord record, final Callback callback) {
        if (!accepting.get()) {
            return Submission.DISABLED;
        }
        if (!reservedIds.add(record.getId())) {
            return Submission.BUSY;
        }
        try {
            worker.execute(new Runnable() {
                @Override
                public void run() {
                    persistRemoval(record, callback);
                }
            });
            return Submission.ACCEPTED;
        } catch (RejectedExecutionException exception) {
            reservedIds.remove(record.getId());
            return Submission.QUEUE_FULL;
        }
    }

    public boolean hasPlacementsFor(String imageKey) {
        AtomicInteger pending = pendingImageCounts.get(imageKey);
        return registry.hasImage(imageKey) || (pending != null && pending.get() > 0);
    }

    public PlacementRegistry getRegistry() {
        return registry;
    }

    /** Installs an already-persisted migration result on the primary server thread. */
    public void installMigratedRecords(Map<UUID, PlacementRecord> records) {
        Map<UUID, PlacementRecord> committed = new LinkedHashMap<UUID, PlacementRecord>(records);
        persistedRecords = committed;
        registry.replace(committed);
    }

    public void shutdown() {
        if (accepting.compareAndSet(true, false)) {
            worker.shutdownNow();
            reservedIds.clear();
            pendingPlacements.clear();
            pendingImageCounts.clear();
        }
    }

    private void persistPlacement(final PlacementRecord record, final Callback callback) {
        try {
            Map<UUID, PlacementRecord> candidate =
                    new LinkedHashMap<UUID, PlacementRecord>(persistedRecords);
            candidate.put(record.getId(), record);
            store.save(candidate);
            persistedRecords = candidate;
            commit(record, candidate, callback);
        } catch (IOException exception) {
            plugin.getLogger().log(Level.SEVERE, "Unable to persist image placement " + record.getId(), exception);
            fail(record, callback);
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.SEVERE, "Unexpected image placement failure " + record.getId(), exception);
            fail(record, callback);
        }
    }

    private void persistRemoval(final PlacementRecord record, final Callback callback) {
        try {
            Map<UUID, PlacementRecord> candidate =
                    new LinkedHashMap<UUID, PlacementRecord>(persistedRecords);
            candidate.remove(record.getId());
            store.save(candidate);
            persistedRecords = candidate;
            commit(record, candidate, callback);
        } catch (IOException exception) {
            plugin.getLogger().log(Level.SEVERE, "Unable to remove image placement " + record.getId(), exception);
            fail(record, callback);
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.SEVERE, "Unexpected image placement removal failure " + record.getId(), exception);
            fail(record, callback);
        }
    }

    private void commit(
            final PlacementRecord record,
            final Map<UUID, PlacementRecord> candidate,
            final Callback callback
    ) {
        final Map<UUID, PlacementRecord> committed =
                new LinkedHashMap<UUID, PlacementRecord>(candidate);
        runSync(new Runnable() {
            @Override
            public void run() {
                registry.replace(committed);
                reservedIds.remove(record.getId());
                clearPendingPlacement(record);
                callback.success(record);
            }
        });
    }

    private void fail(final PlacementRecord record, final Callback callback) {
        runSync(new Runnable() {
            @Override
            public void run() {
                reservedIds.remove(record.getId());
                clearPendingPlacement(record);
                callback.failure();
            }
        });
    }

    private void runSync(Runnable runnable) {
        if (accepting.get() && plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, runnable);
        }
    }

    private void incrementPendingImage(String imageKey) {
        AtomicInteger created = new AtomicInteger();
        AtomicInteger counter = pendingImageCounts.putIfAbsent(imageKey, created);
        (counter == null ? created : counter).incrementAndGet();
    }

    private void clearPendingPlacement(PlacementRecord record) {
        if (!pendingPlacements.remove(record.getId())) {
            return;
        }
        AtomicInteger counter = pendingImageCounts.get(record.getImageKey());
        if (counter != null && counter.decrementAndGet() <= 0) {
            pendingImageCounts.remove(record.getImageKey(), counter);
        }
    }

    public enum Submission {
        ACCEPTED,
        QUEUE_FULL,
        BUSY,
        DISABLED
    }

    public interface Callback {
        void success(PlacementRecord record);

        void failure();
    }

    private static final class PlacementThreadFactory implements ThreadFactory {
        private final JavaPlugin plugin;

        private PlacementThreadFactory(JavaPlugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "ImageTiles-Placement-IO");
            thread.setDaemon(true);
            thread.setUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override
                public void uncaughtException(Thread failedThread, Throwable throwable) {
                    plugin.getLogger().log(Level.SEVERE, "Uncaught ImageTiles placement worker failure", throwable);
                }
            });
            return thread;
        }
    }
}
