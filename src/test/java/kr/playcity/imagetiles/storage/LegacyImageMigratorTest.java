package kr.playcity.imagetiles.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import kr.playcity.imagetiles.core.FitMode;
import kr.playcity.imagetiles.core.GridSize;
import kr.playcity.imagetiles.model.ImageRecord;
import org.junit.jupiter.api.Test;

class LegacyImageMigratorTest {
    @Test
    void replacesOnlyPhysicalIdsAndPreservesMetadata() {
        ImageRecord physical = record("legacy", Arrays.asList(1, 2), false);
        ImageRecord virtual = record("current", Arrays.asList(20_000, 20_001), true);
        Map<String, ImageRecord> records = new LinkedHashMap<String, ImageRecord>();
        records.put(physical.getKey(), physical);
        records.put(virtual.getKey(), virtual);
        AtomicInteger calls = new AtomicInteger();

        LegacyImageMigrator.Result result = LegacyImageMigrator.migrate(
                records,
                new LegacyImageMigrator.IdAllocator() {
                    @Override
                    public List<Integer> allocate(int count) {
                        calls.incrementAndGet();
                        assertEquals(2, count);
                        return Arrays.asList(30_000, 30_001);
                    }
                }
        );

        ImageRecord migrated = result.getRecords().get(physical.getKey());
        assertEquals(1, result.getMigratedCount());
        assertEquals(1, calls.get());
        assertTrue(migrated.usesVirtualMapIds());
        assertEquals(Arrays.asList(30_000, 30_001), migrated.getMapIds());
        assertEquals(physical.getSource(), migrated.getSource());
        assertEquals(physical.getCacheFile(), migrated.getCacheFile());
        assertSame(virtual, result.getRecords().get(virtual.getKey()));
    }

    private static ImageRecord record(String name, List<Integer> ids, boolean virtual) {
        return new ImageRecord(
                name,
                "source.png",
                new GridSize(2, 1),
                FitMode.CONTAIN,
                ids,
                virtual,
                name + ".tiles",
                "abcdef",
                "minecraft-test",
                "tester",
                123L
        );
    }
}
