package kr.playcity.imagetiles.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import kr.playcity.imagetiles.core.FitMode;
import kr.playcity.imagetiles.core.GridSize;
import kr.playcity.imagetiles.model.ImageRecord;
import kr.playcity.imagetiles.model.ImageSourceType;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

public final class YamlImageStore {
    private final Path file;
    private final Logger logger;

    public YamlImageStore(Path file, Logger logger) {
        this.file = file.toAbsolutePath().normalize();
        this.logger = logger;
    }

    public Map<String, ImageRecord> load() {
        if (!Files.isRegularFile(file)) {
            return Collections.emptyMap();
        }
        YamlConfiguration configuration = YamlConfiguration.loadConfiguration(file.toFile());
        ConfigurationSection images = configuration.getConfigurationSection("images");
        if (images == null) {
            return Collections.emptyMap();
        }

        Map<String, ImageRecord> records = new LinkedHashMap<String, ImageRecord>();
        for (String key : images.getKeys(false)) {
            ConfigurationSection section = images.getConfigurationSection(key);
            if (section == null) {
                continue;
            }
            try {
                ImageRecord record = readRecord(section);
                records.put(record.getKey(), record);
            } catch (RuntimeException exception) {
                logger.log(Level.WARNING, "Ignoring invalid image record: " + key, exception);
            }
        }
        return records;
    }

    public void save(Map<String, ImageRecord> records) throws IOException {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.set("schema-version", 5);
        for (ImageRecord record : records.values()) {
            if (!record.usesVirtualMapIds()) {
                throw new IllegalArgumentException(
                        "physical map IDs cannot be persisted; migrate the record to virtual IDs first"
                );
            }
            String base = "images." + nodeKey(record.getKey());
            configuration.set(base + ".name", record.getName());
            configuration.set(base + ".source", record.getSource());
            configuration.set(base + ".source-type", record.getSourceType().id());
            configuration.set(base + ".source-file", record.getSourceFile());
            configuration.set(base + ".width", record.getGrid().getColumns());
            configuration.set(base + ".height", record.getGrid().getRows());
            configuration.set(base + ".fit", record.getFitMode().id());
            configuration.set(base + ".map-ids", record.getMapIds());
            configuration.set(base + ".map-id-mode", "virtual");
            configuration.set(base + ".cache-file", record.getCacheFile());
            configuration.set(base + ".source-sha256", record.getSourceSha256());
            configuration.set(base + ".palette-key", record.getPaletteKey());
            configuration.set(base + ".created-by", record.getCreatedBy());
            configuration.set(base + ".created-at", record.getCreatedAt());
        }

        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temporary = file.resolveSibling(file.getFileName() + "." + UUID.randomUUID() + ".tmp");
        try {
            Files.write(temporary, configuration.saveToString().getBytes(StandardCharsets.UTF_8));
            moveAtomically(temporary, file);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static ImageRecord readRecord(ConfigurationSection section) {
        String name = required(section.getString("name"), "name");
        String source = required(section.getString("source"), "source");
        ImageSourceType sourceType = ImageSourceType.parse(section.getString("source-type", "local"));
        String sourceFile = required(section.getString("source-file", source), "source-file");
        GridSize grid = new GridSize(section.getInt("width"), section.getInt("height"));
        FitMode fit = FitMode.parse(required(section.getString("fit"), "fit"));
        List<Integer> mapIds = new ArrayList<Integer>(section.getIntegerList("map-ids"));
        String mapIdMode = section.getString("map-id-mode", "physical").trim();
        final boolean virtualMapIds;
        if ("virtual".equalsIgnoreCase(mapIdMode)) {
            virtualMapIds = true;
        } else if ("physical".equalsIgnoreCase(mapIdMode)) {
            virtualMapIds = false;
        } else {
            throw new IllegalArgumentException("map-id-mode must be virtual or physical");
        }
        return new ImageRecord(
                name,
                source,
                sourceType,
                sourceFile,
                grid,
                fit,
                mapIds,
                virtualMapIds,
                required(section.getString("cache-file"), "cache-file"),
                required(section.getString("source-sha256"), "source-sha256"),
                required(section.getString("palette-key"), "palette-key"),
                required(section.getString("created-by"), "created-by"),
                section.getLong("created-at")
        );
    }

    private static String required(String value, String path) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(path + " is missing");
        }
        return value.trim();
    }

    private static String nodeKey(String imageKey) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(imageKey.getBytes(StandardCharsets.UTF_8));
    }

    private static void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
