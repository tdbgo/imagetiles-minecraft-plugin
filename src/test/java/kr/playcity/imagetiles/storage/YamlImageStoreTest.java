package kr.playcity.imagetiles.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Logger;
import kr.playcity.imagetiles.core.FitMode;
import kr.playcity.imagetiles.core.GridSize;
import kr.playcity.imagetiles.model.ImageRecord;
import kr.playcity.imagetiles.model.ImageSourceType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

class YamlImageStoreTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void roundTripsNamesContainingDotsAndUnicode() throws IOException {
        YamlImageStore store = new YamlImageStore(
                temporaryDirectory.resolve("data.yml"),
                Logger.getLogger("ImageTilesTest")
        );
        ImageRecord record = new ImageRecord(
                "서울.로고",
                "branding/city.png",
                new GridSize(2, 1),
                FitMode.CONTAIN,
                Arrays.asList(Integer.valueOf(7), Integer.valueOf(8)),
                true,
                repeat('a', 64) + ".tiles",
                repeat('b', 64),
                "minecraft-1.12.2",
                "test-player",
                1234L
        );
        Map<String, ImageRecord> records = new LinkedHashMap<String, ImageRecord>();
        records.put(record.getKey(), record);

        store.save(records);
        Map<String, ImageRecord> loaded = store.load();

        assertTrue(loaded.containsKey(record.getKey()));
        ImageRecord restored = loaded.get(record.getKey());
        assertEquals(record.getName(), restored.getName());
        assertEquals(record.getMapIds(), restored.getMapIds());
        assertTrue(restored.usesVirtualMapIds());
        assertEquals(record.getGrid(), restored.getGrid());
    }

    @Test
    void treatsSchemaOneMapIdsAsPhysicalMaps() throws IOException {
        Path file = temporaryDirectory.resolve("legacy-data.yml");
        YamlImageStore store = new YamlImageStore(file, Logger.getLogger("ImageTilesTest"));
        ImageRecord record = new ImageRecord(
                "legacy",
                "legacy.png",
                new GridSize(1, 1),
                FitMode.CONTAIN,
                Arrays.asList(Integer.valueOf(17)),
                false,
                repeat('a', 64) + ".tiles",
                repeat('b', 64),
                "minecraft-1.12.2",
                "test-player",
                1234L
        );
        Map<String, ImageRecord> records = new LinkedHashMap<String, ImageRecord>();
        records.put(record.getKey(), record);
        assertThrows(IllegalArgumentException.class, () -> store.save(records));

        YamlConfiguration configuration = new YamlConfiguration();
        configuration.set("schema-version", 1);
        String node = "legacy";
        String base = "images." + node;
        configuration.set(base + ".name", record.getName());
        configuration.set(base + ".source", record.getSource());
        configuration.set(base + ".width", record.getGrid().getColumns());
        configuration.set(base + ".height", record.getGrid().getRows());
        configuration.set(base + ".fit", record.getFitMode().id());
        configuration.set(base + ".map-ids", record.getMapIds());
        configuration.set(base + ".materialized-map-ids", Arrays.asList(Integer.valueOf(17)));
        configuration.set(base + ".cache-file", record.getCacheFile());
        configuration.set(base + ".source-sha256", record.getSourceSha256());
        configuration.set(base + ".palette-key", record.getPaletteKey());
        configuration.set(base + ".created-by", record.getCreatedBy());
        configuration.set(base + ".created-at", record.getCreatedAt());
        configuration.save(file.toFile());

        ImageRecord restored = store.load().get(record.getKey());
        assertFalse(restored.usesVirtualMapIds());
        assertEquals(Arrays.asList(Integer.valueOf(17)), restored.getMapIds());

        ImageRecord migrated = new ImageRecord(
                restored.getName(),
                restored.getSource(),
                restored.getGrid(),
                restored.getFitMode(),
                Arrays.asList(Integer.valueOf(20_000)),
                true,
                restored.getCacheFile(),
                restored.getSourceSha256(),
                restored.getPaletteKey(),
                restored.getCreatedBy(),
                restored.getCreatedAt()
        );
        records.clear();
        records.put(migrated.getKey(), migrated);
        store.save(records);

        YamlConfiguration rewritten = YamlConfiguration.loadConfiguration(file.toFile());
        ConfigurationSection images = rewritten.getConfigurationSection("images");
        node = images.getKeys(false).iterator().next();
        assertEquals(5, rewritten.getInt("schema-version"));
        assertEquals("virtual", rewritten.getString("images." + node + ".map-id-mode"));
        assertEquals("local", rewritten.getString("images." + node + ".source-type"));
        assertEquals("legacy.png", rewritten.getString("images." + node + ".source-file"));
        assertFalse(rewritten.contains("images." + node + ".materialized-map-ids"));
    }

    @Test
    void roundTripsImportedSourcesWithoutPersistingUrlSecrets() throws IOException {
        YamlImageStore store = new YamlImageStore(
                temporaryDirectory.resolve("data.yml"),
                Logger.getLogger("ImageTilesTest")
        );
        String importedFile = repeat('c', 64) + ".png";
        ImageRecord record = new ImageRecord(
                "remote",
                "https://example.com/poster.png?[query hidden]",
                ImageSourceType.IMPORTED,
                importedFile,
                new GridSize(1, 1),
                FitMode.CONTAIN,
                Arrays.asList(Integer.valueOf(20_000)),
                true,
                repeat('a', 64) + ".tiles",
                repeat('b', 64),
                "minecraft-test",
                "test-player",
                1234L
        );
        Map<String, ImageRecord> records = new LinkedHashMap<String, ImageRecord>();
        records.put(record.getKey(), record);

        store.save(records);
        ImageRecord restored = store.load().get(record.getKey());

        assertEquals(ImageSourceType.IMPORTED, restored.getSourceType());
        assertEquals(importedFile, restored.getSourceFile());
        assertEquals(record.getSource(), restored.getSource());
        String yaml = new String(
                java.nio.file.Files.readAllBytes(temporaryDirectory.resolve("data.yml")),
                java.nio.charset.StandardCharsets.UTF_8
        );
        assertFalse(yaml.contains("token=secret"));
    }

    private static String repeat(char value, int count) {
        char[] values = new char[count];
        java.util.Arrays.fill(values, value);
        return new String(values);
    }
}
