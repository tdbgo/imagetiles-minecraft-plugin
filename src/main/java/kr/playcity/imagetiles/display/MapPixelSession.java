package kr.playcity.imagetiles.display;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Tracks pixel demand shared by all visible placements in one player session. */
public final class MapPixelSession {
    private final MapPixelQueue queue = new MapPixelQueue();
    private final Map<Integer, Integer> visibleReferences = new HashMap<Integer, Integer>();

    public int retain(List<Integer> mapIds, List<byte[]> tiles) {
        int queued = queue.enqueueAll(mapIds, tiles);
        for (Integer mapId : mapIds) {
            Integer references = visibleReferences.get(mapId);
            visibleReferences.put(mapId, Integer.valueOf(references == null ? 1 : references.intValue() + 1));
        }
        return queued;
    }

    /**
     * Releases one placement. Pending pixels are cancelled only when no other
     * visible placement still uses that map ID; already-sent IDs stay cached.
     */
    public int release(List<Integer> mapIds) {
        if (mapIds == null) {
            throw new IllegalArgumentException("map IDs must not be null");
        }

        Map<Integer, Integer> releases = new LinkedHashMap<Integer, Integer>();
        for (Integer mapId : mapIds) {
            if (mapId == null) {
                throw new IllegalArgumentException("map ID must not be null");
            }
            Integer count = releases.get(mapId);
            releases.put(mapId, Integer.valueOf(count == null ? 1 : count.intValue() + 1));
        }
        for (Map.Entry<Integer, Integer> entry : releases.entrySet()) {
            Integer references = visibleReferences.get(entry.getKey());
            if (references == null || references.intValue() < entry.getValue().intValue()) {
                throw new IllegalStateException("map ID released without a matching visible placement");
            }
        }

        List<Integer> unused = new ArrayList<Integer>();
        for (Map.Entry<Integer, Integer> entry : releases.entrySet()) {
            int remaining = visibleReferences.get(entry.getKey()).intValue() - entry.getValue().intValue();
            if (remaining == 0) {
                visibleReferences.remove(entry.getKey());
                unused.add(entry.getKey());
            } else {
                visibleReferences.put(entry.getKey(), Integer.valueOf(remaining));
            }
        }
        return queue.cancelPending(unused);
    }

    public int drain(int maxPackets, MapPixelQueue.Sender sender) {
        return queue.drain(maxPackets, sender);
    }

    public int pendingCount() {
        return queue.pendingCount();
    }

    public int sentCount() {
        return queue.sentCount();
    }

    public boolean wasSent(int mapId) {
        return queue.wasSent(mapId);
    }

    public int visibleReferenceCount(int mapId) {
        Integer count = visibleReferences.get(Integer.valueOf(mapId));
        return count == null ? 0 : count.intValue();
    }

    public void reset() {
        visibleReferences.clear();
        queue.resetSession();
    }
}
