package kr.playcity.imagetiles.display;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class MapPixelSessionTest {
    @Test
    void cancelsPassByTrafficOnlyAfterTheLastSharedPlacementLeavesView() {
        MapPixelSession session = new MapPixelSession();
        List<Integer> mapIds = mapIds(256);
        List<byte[]> tiles = tiles(256);
        List<Integer> delivered = new ArrayList<Integer>();

        assertEquals(256, session.retain(mapIds, tiles));
        assertEquals(0, session.retain(mapIds, tiles));
        assertEquals(2, session.visibleReferenceCount(0));
        assertEquals(64, session.drain(64, (mapId, pixels) -> delivered.add(Integer.valueOf(mapId))));

        assertEquals(0, session.release(mapIds));
        assertEquals(192, session.pendingCount());
        assertEquals(192, session.release(mapIds));
        assertEquals(0, session.pendingCount());
        assertEquals(0, session.visibleReferenceCount(0));

        assertEquals(192, session.retain(mapIds, tiles), "same-session re-entry queues only unsent map IDs");
        session.drain(MapPixelQueue.UNLIMITED, (mapId, pixels) -> delivered.add(Integer.valueOf(mapId)));
        assertEquals(mapIds, delivered);

        session.reset();
        assertEquals(256, session.retain(mapIds, tiles));
    }

    @Test
    void rejectsUnbalancedReleaseWithoutMutatingReferences() {
        MapPixelSession session = new MapPixelSession();
        List<Integer> mapIds = mapIds(2);

        assertThrows(IllegalStateException.class, () -> session.release(mapIds));
        assertEquals(0, session.visibleReferenceCount(0));
        assertEquals(0, session.pendingCount());
    }

    private static List<Integer> mapIds(int count) {
        List<Integer> values = new ArrayList<Integer>(count);
        for (int index = 0; index < count; index++) {
            values.add(Integer.valueOf(index));
        }
        return values;
    }

    private static List<byte[]> tiles(int count) {
        List<byte[]> values = new ArrayList<byte[]>(count);
        byte[] sharedTile = new byte[128 * 128];
        for (int index = 0; index < count; index++) {
            values.add(sharedTile);
        }
        return values;
    }
}
