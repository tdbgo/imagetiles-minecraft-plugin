package kr.playcity.imagetiles.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import kr.playcity.imagetiles.model.DisplayFacing;
import kr.playcity.imagetiles.model.PlacementRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class YamlPlacementStoreTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void roundTripsPlacementIdentityAndGeometry() throws Exception {
        UUID id = UUID.fromString("12345678-1234-1234-1234-123456789abc");
        PlacementRecord record = new PlacementRecord(
                id,
                "City.Logo",
                UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"),
                "도시 월드",
                -20,
                70,
                31,
                DisplayFacing.UP,
                3,
                "creator",
                1234L
        );
        Map<UUID, PlacementRecord> records = new LinkedHashMap<UUID, PlacementRecord>();
        records.put(id, record);
        YamlPlacementStore store = new YamlPlacementStore(
                temporaryDirectory.resolve("placements.yml"),
                Logger.getAnonymousLogger()
        );

        store.save(records);
        PlacementRecord loaded = store.load().get(id);

        assertEquals("city.logo", loaded.getImageKey());
        assertEquals("도시 월드", loaded.getWorldName());
        assertEquals(-20, loaded.getAnchorX());
        assertEquals(DisplayFacing.UP, loaded.getFacing());
        assertEquals(3, loaded.getRotation());
        assertEquals(1234L, loaded.getCreatedAt());
    }
}
