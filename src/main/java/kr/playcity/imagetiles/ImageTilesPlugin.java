package kr.playcity.imagetiles;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.logging.Level;
import kr.playcity.imagetiles.command.ImageCommand;
import kr.playcity.imagetiles.compat.BukkitCompatibility;
import kr.playcity.imagetiles.config.PluginSettings;
import kr.playcity.imagetiles.display.VirtualDisplayManager;
import kr.playcity.imagetiles.display.VirtualFramePacketAdapter;
import kr.playcity.imagetiles.display.VirtualMapIdAllocator;
import kr.playcity.imagetiles.lang.LanguageManager;
import kr.playcity.imagetiles.migration.CustomImagesMigrationService;
import kr.playcity.imagetiles.model.ImageRecord;
import kr.playcity.imagetiles.model.PlacementRecord;
import kr.playcity.imagetiles.service.ImageService;
import kr.playcity.imagetiles.service.PlacementService;
import kr.playcity.imagetiles.storage.ImageRegistry;
import kr.playcity.imagetiles.storage.LegacyImageMigrator;
import kr.playcity.imagetiles.storage.PlacementRegistry;
import kr.playcity.imagetiles.storage.TileCache;
import kr.playcity.imagetiles.storage.YamlImageStore;
import kr.playcity.imagetiles.storage.YamlPlacementStore;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class ImageTilesPlugin extends JavaPlugin {
    private ImageService imageService;
    private PlacementService placementService;
    private VirtualDisplayManager displayManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        final PluginSettings settings;
        final BukkitCompatibility compatibility;
        try {
            settings = PluginSettings.load(getConfig());
            compatibility = new BukkitCompatibility();
        } catch (RuntimeException exception) {
            getLogger().log(Level.SEVERE, "ImageTiles cannot start with this configuration or server API", exception);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        Path dataDirectory = getDataFolder().toPath();
        Path imageDirectory = dataDirectory.resolve("images");
        Path importDirectory = dataDirectory.resolve("imports");
        YamlImageStore store = new YamlImageStore(dataDirectory.resolve("data.yml"), getLogger());
        ImageRegistry registry = new ImageRegistry();
        Map<String, ImageRecord> loaded = store.load();
        final VirtualMapIdAllocator virtualMapIds;
        try {
            virtualMapIds = new VirtualMapIdAllocator(this, compatibility, loaded.values());
        } catch (RuntimeException exception) {
            getLogger().log(Level.SEVERE, "ImageTiles could not reserve its virtual map ID range", exception);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        try {
            LegacyImageMigrator.Result migration = LegacyImageMigrator.migrate(
                    loaded,
                    new LegacyImageMigrator.IdAllocator() {
                        @Override
                        public java.util.List<Integer> allocate(int count) {
                            return virtualMapIds.allocate(count);
                        }
                    }
            );
            if (migration.getMigratedCount() > 0) {
                store.save(migration.getRecords());
                loaded = migration.getRecords();
                getLogger().info("Migrated " + migration.getMigratedCount()
                        + " legacy physical-map image record(s) to virtual IDs");
            }
        } catch (IOException exception) {
            getLogger().log(Level.SEVERE, "ImageTiles could not persist its virtual-only map migration", exception);
            getServer().getPluginManager().disablePlugin(this);
            return;
        } catch (RuntimeException exception) {
            getLogger().log(Level.SEVERE, "ImageTiles could not migrate legacy physical map IDs", exception);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        registry.replace(loaded);
        TileCache cache = new TileCache(dataDirectory.resolve("cache"));
        YamlPlacementStore placementStore = new YamlPlacementStore(
                dataDirectory.resolve("placements.yml"),
                getLogger()
        );
        PlacementRegistry placementRegistry = new PlacementRegistry();
        Map<java.util.UUID, PlacementRecord> loadedPlacements = placementStore.load();
        placementRegistry.replace(loadedPlacements);

        LanguageManager languages;
        try {
            languages = new LanguageManager(this, compatibility, settings);
        } catch (RuntimeException exception) {
            getLogger().log(Level.SEVERE, "ImageTiles could not load its language resources", exception);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        imageService = new ImageService(
                this,
                settings,
                compatibility,
                virtualMapIds,
                registry,
                store,
                cache,
                imageDirectory,
                importDirectory
        );
        try {
            imageService.start();
        } catch (IOException exception) {
            getLogger().log(Level.SEVERE, "ImageTiles could not create its data directories", exception);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        placementService = new PlacementService(
                this,
                placementRegistry,
                placementStore,
                settings.getWorkerQueueSize()
        );
        try {
            displayManager = new VirtualDisplayManager(
                    this,
                    settings,
                    placementRegistry,
                    imageService,
                    new VirtualFramePacketAdapter()
            );
            displayManager.start();
        } catch (RuntimeException exception) {
            getLogger().log(Level.SEVERE, "ImageTiles could not initialize virtual image packets", exception);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        PluginCommand imageCommand = getCommand("image");
        if (imageCommand == null) {
            getLogger().severe("The image command is missing from plugin.yml");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        ImageCommand executor = new ImageCommand(imageService, placementService, languages, settings);
        imageCommand.setExecutor(executor);
        imageCommand.setTabCompleter(executor);

        try {
            new CustomImagesMigrationService(
                    this,
                    getConfig().getString("migration.custom-images.mode", "off"),
                    getConfig().getString("migration.custom-images.database", "../Images/images.db"),
                    imageService,
                    placementService,
                    virtualMapIds,
                    cache,
                    store,
                    placementStore
            ).start();
        } catch (RuntimeException exception) {
            getLogger().log(Level.SEVERE, "ImageTiles could not configure the CustomImages migration", exception);
        }

        getLogger().info("Enabled ImageTiles " + getDescription().getVersion()
                + " with compatibility adapter " + compatibility.describe()
                + "; map IDs=" + virtualMapIds.describe()
                + "; registered images=" + loaded.size()
                + "; virtual placements=" + loadedPlacements.size());
    }

    @Override
    public void onDisable() {
        if (displayManager != null) {
            displayManager.shutdown();
            displayManager = null;
        }
        if (placementService != null) {
            placementService.shutdown();
            placementService = null;
        }
        if (imageService != null) {
            imageService.shutdown();
            imageService = null;
        }
    }
}
