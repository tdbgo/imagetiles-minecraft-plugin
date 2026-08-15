package kr.playcity.imagetiles.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import kr.playcity.imagetiles.model.DisplayFacing;
import kr.playcity.imagetiles.model.PlacementRecord;
import org.junit.jupiter.api.Test;

class PlacementRegistryTest {
    @Test
    void resolvesUniquePrefixesAndIndexesNegativeCoordinates() {
        UUID world = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        PlacementRecord first = record(
                "12345678-1234-1234-1234-123456789abc",
                world,
                -17,
                -17
        );
        PlacementRecord second = record(
                "1234ffff-1234-1234-1234-123456789abc",
                world,
                100,
                100
        );
        Map<UUID, PlacementRecord> records = new LinkedHashMap<UUID, PlacementRecord>();
        records.put(first.getId(), first);
        records.put(second.getId(), second);

        PlacementRegistry registry = new PlacementRegistry();
        registry.replace(records);

        assertSame(first, registry.find("12345678"));
        assertNull(registry.find("1234"));
        assertEquals(1, registry.nearby(world, -16.0D, -16.0D, 2.0D).size());
        assertEquals(0, registry.nearby(UUID.randomUUID(), -16.0D, -16.0D, 2.0D).size());
    }

    private static PlacementRecord record(String id, UUID world, int x, int z) {
        return new PlacementRecord(
                UUID.fromString(id),
                "image",
                world,
                "world",
                x,
                64,
                z,
                DisplayFacing.NORTH,
                "creator",
                1L
        );
    }
}
