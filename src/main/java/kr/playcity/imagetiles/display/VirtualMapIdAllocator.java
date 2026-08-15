package kr.playcity.imagetiles.display;

import com.bergerkiller.bukkit.common.internal.CommonPlugin;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.IntPredicate;
import kr.playcity.imagetiles.compat.BukkitCompatibility;
import kr.playcity.imagetiles.core.VirtualMapIdPool;
import kr.playcity.imagetiles.model.ImageRecord;
import org.bukkit.plugin.java.JavaPlugin;

/** Isolates BKCommonLib's global map-ID reservation boundary. */
public final class VirtualMapIdAllocator {
    private static final int LEGACY_MINIMUM_ID = 16_384;
    private static final int LEGACY_MAXIMUM_ID = Short.MAX_VALUE;
    private static final int MODERN_MINIMUM_ID = 1_900_000_000;
    private static final int MODERN_MAXIMUM_ID = 2_000_000_000;

    private final BukkitCompatibility compatibility;
    private final VirtualMapIdPool pool;

    public VirtualMapIdAllocator(
            JavaPlugin plugin,
            BukkitCompatibility compatibility,
            Collection<ImageRecord> records
    ) {
        this.compatibility = compatibility;
        List<Integer> existing = new ArrayList<Integer>();
        for (ImageRecord record : records) {
            if (record.usesVirtualMapIds()) {
                existing.addAll(record.getMapIds());
            }
        }
        if (compatibility.usesLegacyMapIds()) {
            for (Integer mapId : existing) {
                if (mapId.intValue() > Short.MAX_VALUE) {
                    throw new IllegalStateException(
                            "virtual map ID " + mapId
                                    + " cannot be represented after downgrading to the legacy short-ID API"
                    );
                }
            }
        }
        this.pool = compatibility.usesLegacyMapIds()
                ? new VirtualMapIdPool(LEGACY_MINIMUM_ID, LEGACY_MAXIMUM_ID, existing)
                : new VirtualMapIdPool(MODERN_MINIMUM_ID, MODERN_MAXIMUM_ID, existing);

        for (Integer mapId : existing) {
            if (compatibility.hasPhysicalMap(mapId.intValue())) {
                throw new IllegalStateException("virtual map ID conflicts with a physical map: " + mapId);
            }
        }
        if (!CommonPlugin.hasInstance()) {
            throw new IllegalStateException("BKCommonLib map controller is unavailable");
        }
        CommonPlugin.getInstance().getMapController().registerMapFilter(
                plugin,
                new IntPredicate() {
                    @Override
                    public boolean test(int value) {
                        return pool.blocksExternalAllocation(value);
                    }
                }
        );
    }

    public List<Integer> allocate(int count) {
        return pool.allocate(count, new IntPredicate() {
            @Override
            public boolean test(int value) {
                return compatibility.hasPhysicalMap(value);
            }
        });
    }

    public void release(ImageRecord record) {
        if (record.usesVirtualMapIds()) {
            pool.release(record.getMapIds());
        }
    }

    public void release(List<Integer> mapIds) {
        pool.release(mapIds);
    }

    public String describe() {
        return (compatibility.usesLegacyMapIds() ? "legacy-short" : "modern-int")
                + ':' + pool.getMinimumId() + '-' + pool.getMaximumId()
                + ", reserved=" + pool.size();
    }
}
