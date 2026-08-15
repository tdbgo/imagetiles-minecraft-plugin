package kr.playcity.imagetiles.migration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import kr.playcity.imagetiles.core.FitMode;
import kr.playcity.imagetiles.core.ImageNames;
import kr.playcity.imagetiles.display.VirtualMapIdAllocator;
import kr.playcity.imagetiles.model.ImageRecord;
import kr.playcity.imagetiles.model.ImageSourceType;
import kr.playcity.imagetiles.model.PlacementRecord;
import kr.playcity.imagetiles.service.ImageService;
import kr.playcity.imagetiles.service.PlacementService;
import kr.playcity.imagetiles.storage.TileCache;
import kr.playcity.imagetiles.storage.YamlImageStore;
import kr.playcity.imagetiles.storage.YamlPlacementStore;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/** One-shot, journaled migration from Images/CustomImages 2.5.x. */
public final class CustomImagesMigrationService {
    private static final String MARKER_FILE = "customimages-migration.yml";

    private final JavaPlugin plugin;
    private final String mode;
    private final Path database;
    private final Path marker;
    private final ImageService images;
    private final PlacementService placements;
    private final VirtualMapIdAllocator mapIds;
    private final TileCache cache;
    private final YamlImageStore imageStore;
    private final YamlPlacementStore placementStore;

    public CustomImagesMigrationService(
            JavaPlugin plugin,
            String configuredMode,
            String configuredDatabase,
            ImageService images,
            PlacementService placements,
            VirtualMapIdAllocator mapIds,
            TileCache cache,
            YamlImageStore imageStore,
            YamlPlacementStore placementStore
    ) {
        this.plugin = plugin;
        this.mode = normalizeMode(configuredMode);
        Path dataDirectory = plugin.getDataFolder().toPath().toAbsolutePath().normalize();
        Path pluginsDirectory = dataDirectory.getParent();
        Path candidate = dataDirectory.resolve(configuredDatabase == null
                ? "../Images/images.db"
                : configuredDatabase.trim()).normalize();
        if (pluginsDirectory == null || !candidate.startsWith(pluginsDirectory)) {
            throw new IllegalArgumentException("migration database must remain inside the plugins directory");
        }
        this.database = candidate;
        this.marker = dataDirectory.resolve(MARKER_FILE);
        this.images = images;
        this.placements = placements;
        this.mapIds = mapIds;
        this.cache = cache;
        this.imageStore = imageStore;
        this.placementStore = placementStore;
    }

    public void start() {
        if ("off".equals(mode)) {
            return;
        }
        if ("complete".equals(markerStatus())) {
            plugin.getLogger().info("CustomImages migration is already complete; source database was not reopened");
            return;
        }
        if ("apply".equals(mode)
                && (!images.getRegistry().list().isEmpty() || !placements.getRegistry().list().isEmpty())) {
            plugin.getLogger().severe(
                    "CustomImages migration refused: ImageTiles already contains images or placements and no "
                            + "completed migration marker exists"
            );
            return;
        }
        plugin.getLogger().info("Starting CustomImages " + mode + " migration from " + database);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            @Override
            public void run() {
                readAndPlan();
            }
        });
    }

    private void readAndPlan() {
        try {
            final CustomImagesDatabaseReader.Result read = new CustomImagesDatabaseReader().read(database);
            final CustomImagesMigrationPlanner.Plan plan = new CustomImagesMigrationPlanner().plan(read);
            final long createdAt = Files.getLastModifiedTime(database).toMillis();
            if ("dry-run".equals(mode)) {
                plugin.getLogger().info("CustomImages dry run passed: rows=" + plan.getPlacements().size()
                        + ", tiles=" + plan.getTileCount()
                        + ", database-bytes=" + plan.getDatabaseBytes()
                        + ", sha256=" + plan.getDatabaseSha256());
                return;
            }
            runSync(new Runnable() {
                @Override
                public void run() {
                    resolveAndAllocate(plan, createdAt);
                }
            });
        } catch (IOException exception) {
            plugin.getLogger().log(Level.SEVERE, "CustomImages migration validation failed; no target data changed", exception);
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.SEVERE, "Unexpected CustomImages migration validation failure", exception);
        }
    }

    private void resolveAndAllocate(CustomImagesMigrationPlanner.Plan plan, long createdAt) {
        final ResolvedMigration resolved;
        try {
            resolved = resolve(plan, createdAt);
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.SEVERE, "CustomImages migration could not resolve worlds or virtual IDs", exception);
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, new Runnable() {
            @Override
            public void run() {
                persist(resolved);
            }
        });
    }

    private ResolvedMigration resolve(CustomImagesMigrationPlanner.Plan plan, long createdAt) {
        Map<String, Definition> definitionsByIdentity = new LinkedHashMap<String, Definition>();
        Map<String, Definition> definitionsByName = new LinkedHashMap<String, Definition>();
        Map<Integer, Definition> definitionByLegacyId = new HashMap<Integer, Definition>();
        for (CustomImagesMigrationPlanner.LegacyPlacement legacy : plan.getPlacements()) {
            String base = sanitizeName(legacy.getImageName(), legacy.getLegacyId());
            String identity = ImageNames.key(base) + ':' + legacy.getContentSha256();
            Definition definition = definitionsByIdentity.get(identity);
            if (definition == null) {
                String name = uniqueName(base, legacy.getLegacyId(), definitionsByName);
                definition = new Definition(name, legacy);
                definitionsByIdentity.put(identity, definition);
                definitionsByName.put(ImageNames.key(name), definition);
            }
            definitionByLegacyId.put(Integer.valueOf(legacy.getLegacyId()), definition);
        }

        List<List<Integer>> reservations = new ArrayList<List<Integer>>();
        try {
            for (Definition definition : definitionsByName.values()) {
                definition.mapIds = mapIds.allocate(definition.legacy.getGrid().getTileCount());
                reservations.add(definition.mapIds);
            }
            Map<UUID, PlacementRecord> placementRecords = new LinkedHashMap<UUID, PlacementRecord>();
            for (CustomImagesMigrationPlanner.LegacyPlacement legacy : plan.getPlacements()) {
                World world = Bukkit.getWorld(legacy.getWorldName());
                if (world == null) {
                    throw new IllegalStateException("legacy world is not loaded: " + legacy.getWorldName());
                }
                Definition definition = definitionByLegacyId.get(Integer.valueOf(legacy.getLegacyId()));
                UUID id = UUID.nameUUIDFromBytes(("ImageTiles:CustomImages:"
                        + plan.getDatabaseSha256() + ':' + legacy.getLegacyId()).getBytes(StandardCharsets.UTF_8));
                PlacementRecord record = new PlacementRecord(
                        id,
                        definition.name,
                        world.getUID(),
                        world.getName(),
                        legacy.getAnchorX(),
                        legacy.getAnchorY(),
                        legacy.getAnchorZ(),
                        legacy.getFacing(),
                        legacy.getRotation(),
                        legacy.getCreator() == null ? "unknown" : legacy.getCreator().toString(),
                        createdAt
                );
                placementRecords.put(id, record);
            }
            return new ResolvedMigration(plan, new ArrayList<Definition>(definitionsByName.values()),
                    placementRecords, createdAt, reservations);
        } catch (RuntimeException exception) {
            for (List<Integer> reservation : reservations) {
                mapIds.release(reservation);
            }
            throw exception;
        }
    }

    private void persist(final ResolvedMigration migration) {
        try {
            writeMarker("applying", migration.plan, 0, 0);
            Map<String, ImageRecord> imageRecords = new LinkedHashMap<String, ImageRecord>();
            Map<String, List<byte[]>> tilesByCache = new HashMap<String, List<byte[]>>();
            for (Definition definition : migration.definitions) {
                String cacheFile = cache.write(definition.legacy.getGrid(), definition.legacy.getTiles());
                String source = "Images/images.db#" + definition.legacy.getLegacyId();
                ImageRecord record = new ImageRecord(
                        definition.name,
                        source,
                        ImageSourceType.LEGACY,
                        source,
                        definition.legacy.getGrid(),
                        FitMode.STRETCH,
                        definition.mapIds,
                        true,
                        cacheFile,
                        definition.legacy.getContentSha256(),
                        images.getCompatibility().getPaletteKey(),
                        definition.legacy.getCreator() == null
                                ? "unknown"
                                : definition.legacy.getCreator().toString(),
                        migration.createdAt
                );
                imageRecords.put(record.getKey(), record);
                tilesByCache.put(cacheFile, definition.legacy.getTiles());
            }
            imageStore.save(imageRecords);
            placementStore.save(migration.placementRecords);
            writeMarker("complete", migration.plan, imageRecords.size(), migration.placementRecords.size());

            final Map<String, ImageRecord> committedImages = imageRecords;
            final Map<String, List<byte[]>> committedTiles = tilesByCache;
            runSync(new Runnable() {
                @Override
                public void run() {
                    images.installMigratedRecords(committedImages, committedTiles);
                    placements.installMigratedRecords(migration.placementRecords);
                    plugin.getLogger().info("CustomImages migration complete: images=" + committedImages.size()
                            + ", placements=" + migration.placementRecords.size()
                            + ", source-tiles=" + migration.plan.getTileCount());
                }
            });
        } catch (final IOException exception) {
            releaseOnPrimaryThread(migration.reservations);
            plugin.getLogger().log(Level.SEVERE,
                    "CustomImages migration persistence failed; source database remains unchanged", exception);
        } catch (final RuntimeException exception) {
            releaseOnPrimaryThread(migration.reservations);
            plugin.getLogger().log(Level.SEVERE, "Unexpected CustomImages migration persistence failure", exception);
        }
    }

    private void releaseOnPrimaryThread(final List<List<Integer>> reservations) {
        runSync(new Runnable() {
            @Override
            public void run() {
                for (List<Integer> reservation : reservations) {
                    mapIds.release(reservation);
                }
            }
        });
    }

    private void writeMarker(String status, CustomImagesMigrationPlanner.Plan plan,
            int imageCount, int placementCount) throws IOException {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.set("schema-version", 1);
        configuration.set("status", status);
        configuration.set("source", "Images/images.db");
        configuration.set("source-sha256", plan.getDatabaseSha256());
        configuration.set("source-bytes", plan.getDatabaseBytes());
        configuration.set("source-rows", plan.getPlacements().size());
        configuration.set("source-tiles", plan.getTileCount());
        configuration.set("images", imageCount);
        configuration.set("placements", placementCount);
        Path temporary = marker.resolveSibling(marker.getFileName() + "." + UUID.randomUUID() + ".tmp");
        Files.createDirectories(marker.getParent());
        try {
            Files.write(temporary, configuration.saveToString().getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(temporary, marker, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, marker, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private String markerStatus() {
        if (!Files.isRegularFile(marker)) {
            return "missing";
        }
        return YamlConfiguration.loadConfiguration(marker.toFile()).getString("status", "unknown")
                .trim().toLowerCase(Locale.ROOT);
    }

    private void runSync(Runnable task) {
        if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    private static String normalizeMode(String value) {
        String normalized = value == null ? "off" : value.trim().toLowerCase(Locale.ROOT);
        if (!"off".equals(normalized) && !"dry-run".equals(normalized) && !"apply".equals(normalized)) {
            throw new IllegalArgumentException("migration.custom-images.mode must be off, dry-run, or apply");
        }
        return normalized;
    }

    private static String sanitizeName(String original, int id) {
        String candidate = original == null ? "" : original.trim()
                .replaceAll("[^\\p{L}\\p{N}._-]+", "_")
                .replaceAll("^_+|_+$", "");
        if (candidate.isEmpty()) {
            candidate = "legacy-" + id;
        }
        if (candidate.length() > 64) {
            candidate = candidate.substring(0, 64);
        }
        return candidate;
    }

    private static String uniqueName(String base, int legacyId, Map<String, Definition> used) {
        if (!used.containsKey(ImageNames.key(base))) {
            return base;
        }
        String suffix = "-legacy" + legacyId;
        String prefix = base.substring(0, Math.min(base.length(), 64 - suffix.length()));
        String candidate = prefix + suffix;
        int sequence = 2;
        while (used.containsKey(ImageNames.key(candidate))) {
            suffix = "-legacy" + legacyId + '-' + sequence++;
            prefix = base.substring(0, Math.min(base.length(), 64 - suffix.length()));
            candidate = prefix + suffix;
        }
        return candidate;
    }

    private static final class Definition {
        private final String name;
        private final CustomImagesMigrationPlanner.LegacyPlacement legacy;
        private List<Integer> mapIds = Collections.emptyList();

        private Definition(String name, CustomImagesMigrationPlanner.LegacyPlacement legacy) {
            this.name = name;
            this.legacy = legacy;
        }
    }

    private static final class ResolvedMigration {
        private final CustomImagesMigrationPlanner.Plan plan;
        private final List<Definition> definitions;
        private final Map<UUID, PlacementRecord> placementRecords;
        private final long createdAt;
        private final List<List<Integer>> reservations;

        private ResolvedMigration(CustomImagesMigrationPlanner.Plan plan, List<Definition> definitions,
                Map<UUID, PlacementRecord> placementRecords, long createdAt,
                List<List<Integer>> reservations) {
            this.plan = plan;
            this.definitions = definitions;
            this.placementRecords = placementRecords;
            this.createdAt = createdAt;
            this.reservations = reservations;
        }
    }
}
