package kr.playcity.imagetiles.display;

import java.util.HashSet;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keeps map pixels ordered and de-duplicated for one player session.
 * Tile arrays are immutable cache values and are referenced rather than copied.
 */
public final class MapPixelQueue {
    public static final int UNLIMITED = -1;
    private static final int MAP_PIXELS = 128 * 128;

    private final Map<Integer, byte[]> pending = new LinkedHashMap<Integer, byte[]>();
    private final Set<Integer> sent = new HashSet<Integer>();

    public boolean enqueue(int mapId, byte[] pixels) {
        validatePixels(pixels);
        Integer key = Integer.valueOf(mapId);
        if (sent.contains(key) || pending.containsKey(key)) {
            return false;
        }
        pending.put(key, pixels);
        return true;
    }

    /** Validates the complete batch before mutating the queue. */
    public int enqueueAll(List<Integer> mapIds, List<byte[]> tiles) {
        if (mapIds == null || tiles == null || mapIds.size() != tiles.size()) {
            throw new IllegalArgumentException("map IDs and tiles must have the same size");
        }
        for (int index = 0; index < mapIds.size(); index++) {
            if (mapIds.get(index) == null) {
                throw new IllegalArgumentException("map ID must not be null");
            }
            validatePixels(tiles.get(index));
        }

        int added = 0;
        for (int index = 0; index < mapIds.size(); index++) {
            if (enqueue(mapIds.get(index).intValue(), tiles.get(index))) {
                added++;
            }
        }
        return added;
    }

    /**
     * Sends up to {@code maxPackets} entries. A failed send remains at the
     * front of the queue and is not marked as sent, so a later tick can retry.
     */
    public int drain(int maxPackets, Sender sender) {
        validateBudget(maxPackets);
        if (sender == null) {
            throw new IllegalArgumentException("sender must not be null");
        }

        int budget = maxPackets == UNLIMITED ? Integer.MAX_VALUE : maxPackets;
        int delivered = 0;
        Iterator<Map.Entry<Integer, byte[]>> iterator = pending.entrySet().iterator();
        while (iterator.hasNext() && delivered < budget) {
            Map.Entry<Integer, byte[]> entry = iterator.next();
            sender.send(entry.getKey().intValue(), entry.getValue());
            iterator.remove();
            sent.add(entry.getKey());
            delivered++;
        }
        return delivered;
    }

    public int pendingCount() {
        return pending.size();
    }

    public int sentCount() {
        return sent.size();
    }

    /** Removes work that is no longer referenced by any visible placement. */
    public int cancelPending(Collection<Integer> mapIds) {
        if (mapIds == null) {
            throw new IllegalArgumentException("map IDs must not be null");
        }
        int removed = 0;
        for (Integer mapId : mapIds) {
            if (mapId != null && pending.remove(mapId) != null) {
                removed++;
            }
        }
        return removed;
    }

    public boolean wasSent(int mapId) {
        return sent.contains(Integer.valueOf(mapId));
    }

    /** Starts a new client session, in which every map must be sent again. */
    public void resetSession() {
        pending.clear();
        sent.clear();
    }

    private static void validatePixels(byte[] pixels) {
        if (pixels == null || pixels.length != MAP_PIXELS) {
            throw new IllegalArgumentException("map tile must contain exactly 16384 pixels");
        }
    }

    private static void validateBudget(int maxPackets) {
        if (maxPackets != UNLIMITED && maxPackets < 1) {
            throw new IllegalArgumentException("map packet budget must be -1 or positive");
        }
    }

    public interface Sender {
        void send(int mapId, byte[] pixels);
    }
}
