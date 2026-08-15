package kr.playcity.imagetiles.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntPredicate;

/**
 * Allocates stable, non-reused map IDs from the top of a bounded range.
 * The concurrent membership check is used by BKCommonLib's packet filter.
 */
public final class VirtualMapIdPool {
    private final int minimumId;
    private final int maximumId;
    private final Set<Integer> reserved;
    private int nextCandidate;

    public VirtualMapIdPool(int minimumId, int maximumId, Collection<Integer> initiallyReserved) {
        if (minimumId < 0 || maximumId < minimumId) {
            throw new IllegalArgumentException("invalid virtual map ID range");
        }
        this.minimumId = minimumId;
        this.maximumId = maximumId;
        this.nextCandidate = maximumId;
        this.reserved = ConcurrentHashMap.newKeySet();
        if (initiallyReserved != null) {
            for (Integer mapId : initiallyReserved) {
                // Existing IDs may come from a narrower allocation range used by an older
                // server version. They remain reserved after an upgrade; only fresh IDs
                // are restricted to this pool's current allocation range.
                if (mapId == null || mapId.intValue() < 0 || !reserved.add(mapId)) {
                    throw new IllegalArgumentException("invalid or duplicate reserved virtual map ID");
                }
            }
        }
    }

    public synchronized List<Integer> allocate(int count, IntPredicate externallyOccupied) {
        if (count < 1) {
            throw new IllegalArgumentException("virtual map ID count must be positive");
        }
        if (externallyOccupied == null) {
            throw new IllegalArgumentException("external map ID check is required");
        }

        int originalNextCandidate = nextCandidate;
        List<Integer> allocated = new ArrayList<Integer>(count);
        while (allocated.size() < count && nextCandidate >= minimumId) {
            int candidate = nextCandidate--;
            Integer boxed = Integer.valueOf(candidate);
            if (reserved.contains(boxed) || externallyOccupied.test(candidate)) {
                continue;
            }
            reserved.add(boxed);
            allocated.add(boxed);
        }
        if (allocated.size() != count) {
            reserved.removeAll(allocated);
            nextCandidate = originalNextCandidate;
            throw new IllegalStateException("virtual map ID range is exhausted");
        }
        return Collections.unmodifiableList(allocated);
    }

    public void release(Collection<Integer> mapIds) {
        if (mapIds != null) {
            reserved.removeAll(mapIds);
        }
    }

    public boolean contains(int mapId) {
        return reserved.contains(Integer.valueOf(mapId));
    }

    /** True when BKCommonLib and physical maps must not allocate this ID. */
    public boolean blocksExternalAllocation(int mapId) {
        return contains(mapId) || (mapId >= minimumId && mapId <= maximumId);
    }

    public int size() {
        return reserved.size();
    }

    public int getMinimumId() {
        return minimumId;
    }

    public int getMaximumId() {
        return maximumId;
    }
}
