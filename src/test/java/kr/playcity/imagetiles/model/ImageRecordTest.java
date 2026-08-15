package kr.playcity.imagetiles.model;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import kr.playcity.imagetiles.core.FitMode;
import kr.playcity.imagetiles.core.GridSize;
import org.junit.jupiter.api.Test;

class ImageRecordTest {
    @Test
    void supportsVirtualMapIdsWithoutAnyPhysicalMapState() {
        ImageRecord record = record(Arrays.asList(Integer.valueOf(20_000), Integer.valueOf(19_999)), true);

        assertTrue(record.usesVirtualMapIds());
    }

    @Test
    void rejectsDuplicateMapIds() {
        assertThrows(
                IllegalArgumentException.class,
                () -> record(Arrays.asList(Integer.valueOf(5), Integer.valueOf(5)), true)
        );
    }

    @Test
    void retainsPhysicalModeOnlyForLegacyMigrationDetection() {
        ImageRecord record = record(Arrays.asList(Integer.valueOf(5), Integer.valueOf(6)), false);

        assertFalse(record.usesVirtualMapIds());
    }

    @Test
    void rejectsNegativeMapIds() {
        assertThrows(
                IllegalArgumentException.class,
                () -> record(Arrays.asList(Integer.valueOf(-1), Integer.valueOf(2)), true)
        );
    }

    @Test
    void keepsImportedSourceIdentitySeparateFromItsSafeDisplayName() {
        ImageRecord record = new ImageRecord(
                "remote",
                "https://example.com/poster.png?[query hidden]",
                ImageSourceType.IMPORTED,
                "abc.png",
                new GridSize(1, 1),
                FitMode.CONTAIN,
                Arrays.asList(Integer.valueOf(20_000)),
                true,
                "cache.tiles",
                "source-hash",
                "minecraft-test",
                "tester",
                1L
        );

        assertTrue(record.getSourceType() == ImageSourceType.IMPORTED);
        assertTrue("abc.png".equals(record.getSourceFile()));
    }

    private static ImageRecord record(java.util.List<Integer> mapIds, boolean virtualMapIds) {
        return new ImageRecord(
                "test",
                "test.png",
                new GridSize(2, 1),
                FitMode.CONTAIN,
                mapIds,
                virtualMapIds,
                "cache.tiles",
                "source-hash",
                "minecraft-test",
                "tester",
                1L
        );
    }
}
