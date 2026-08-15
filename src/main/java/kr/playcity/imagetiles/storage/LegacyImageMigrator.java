package kr.playcity.imagetiles.storage;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import kr.playcity.imagetiles.model.ImageRecord;

/** Converts records created by the former physical-map implementation to virtual IDs. */
public final class LegacyImageMigrator {
    private LegacyImageMigrator() {
    }

    public static Result migrate(Map<String, ImageRecord> records, IdAllocator allocator) {
        Map<String, ImageRecord> migrated = new LinkedHashMap<String, ImageRecord>(records.size());
        int migratedCount = 0;
        for (ImageRecord record : records.values()) {
            ImageRecord current = record;
            if (!record.usesVirtualMapIds()) {
                List<Integer> virtualIds = allocator.allocate(record.getGrid().getTileCount());
                current = new ImageRecord(
                        record.getName(),
                        record.getSource(),
                        record.getSourceType(),
                        record.getSourceFile(),
                        record.getGrid(),
                        record.getFitMode(),
                        virtualIds,
                        true,
                        record.getCacheFile(),
                        record.getSourceSha256(),
                        record.getPaletteKey(),
                        record.getCreatedBy(),
                        record.getCreatedAt()
                );
                migratedCount++;
            }
            migrated.put(current.getKey(), current);
        }
        return new Result(migrated, migratedCount);
    }

    public interface IdAllocator {
        List<Integer> allocate(int count);
    }

    public static final class Result {
        private final Map<String, ImageRecord> records;
        private final int migratedCount;

        private Result(Map<String, ImageRecord> records, int migratedCount) {
            this.records = Collections.unmodifiableMap(records);
            this.migratedCount = migratedCount;
        }

        public Map<String, ImageRecord> getRecords() {
            return records;
        }

        public int getMigratedCount() {
            return migratedCount;
        }
    }
}
