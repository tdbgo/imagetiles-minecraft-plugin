package kr.playcity.imagetiles.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import kr.playcity.imagetiles.model.DisplayFacing;
import kr.playcity.imagetiles.model.PlacementRecord;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

public final class YamlPlacementStore {
    private final Path file;
    private final Logger logger;

    public YamlPlacementStore(Path file, Logger logger) {
        this.file = file.toAbsolutePath().normalize();
        this.logger = logger;
    }

    public Map<UUID, PlacementRecord> load() {
        if (!Files.isRegularFile(file)) {
            return Collections.emptyMap();
        }
        YamlConfiguration configuration = YamlConfiguration.loadConfiguration(file.toFile());
        ConfigurationSection placements = configuration.getConfigurationSection("placements");
        if (placements == null) {
            return Collections.emptyMap();
        }
        Map<UUID, PlacementRecord> records = new LinkedHashMap<UUID, PlacementRecord>();
        for (String key : placements.getKeys(false)) {
            ConfigurationSection section = placements.getConfigurationSection(key);
            if (section == null) {
                continue;
            }
            try {
                PlacementRecord record = readRecord(UUID.fromString(key), section);
                records.put(record.getId(), record);
            } catch (RuntimeException exception) {
                logger.log(Level.WARNING, "Ignoring invalid image placement: " + key, exception);
            }
        }
        return records;
    }

    public void save(Map<UUID, PlacementRecord> records) throws IOException {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.set("schema-version", 2);
        for (PlacementRecord record : records.values()) {
            String base = "placements." + record.getId().toString();
            configuration.set(base + ".image", record.getImageKey());
            configuration.set(base + ".world-uuid", record.getWorldId().toString());
            configuration.set(base + ".world-name", record.getWorldName());
            configuration.set(base + ".x", record.getAnchorX());
            configuration.set(base + ".y", record.getAnchorY());
            configuration.set(base + ".z", record.getAnchorZ());
            configuration.set(base + ".facing", record.getFacing().id());
            configuration.set(base + ".rotation", record.getRotation());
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

    private static PlacementRecord readRecord(UUID id, ConfigurationSection section) {
        return new PlacementRecord(
                id,
                required(section.getString("image"), "image"),
                UUID.fromString(required(section.getString("world-uuid"), "world-uuid")),
                required(section.getString("world-name"), "world-name"),
                section.getInt("x"),
                section.getInt("y"),
                section.getInt("z"),
                DisplayFacing.parse(required(section.getString("facing"), "facing")),
                section.getInt("rotation", 0),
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

    private static void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
