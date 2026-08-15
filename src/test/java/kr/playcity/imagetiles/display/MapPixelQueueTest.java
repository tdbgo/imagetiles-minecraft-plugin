package kr.playcity.imagetiles.display;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class MapPixelQueueTest {
    @Test
    void pacesLargeQueueWithoutDroppingOrReorderingPackets() {
        MapPixelQueue queue = new MapPixelQueue();
        queue.enqueueAll(mapIds(256), tiles(256));
        List<Integer> delivered = new ArrayList<Integer>();

        for (int tick = 0; tick < 4; tick++) {
            assertEquals(64, queue.drain(64, sender(delivered)));
        }

        assertEquals(mapIds(256), delivered);
        assertEquals(0, queue.pendingCount());
        assertEquals(256, queue.sentCount());
    }

    @Test
    void deduplicatesSharedImagesAndResendsOnlyForANewSession() {
        MapPixelQueue queue = new MapPixelQueue();
        List<Integer> mapIds = mapIds(8);
        List<byte[]> tiles = tiles(8);

        assertEquals(8, queue.enqueueAll(mapIds, tiles));
        assertEquals(0, queue.enqueueAll(mapIds, tiles));
        assertEquals(8, queue.pendingCount());
        assertEquals(8, queue.drain(MapPixelQueue.UNLIMITED, sender(new ArrayList<Integer>())));
        assertEquals(0, queue.enqueueAll(mapIds, tiles));

        queue.resetSession();

        assertEquals(8, queue.enqueueAll(mapIds, tiles));
        assertEquals(8, queue.pendingCount());
    }

    @Test
    void failedSendRemainsQueuedForSafeRetry() {
        MapPixelQueue queue = new MapPixelQueue();
        queue.enqueueAll(mapIds(3), tiles(3));
        List<Integer> delivered = new ArrayList<Integer>();
        boolean[] failSecondOnce = {true};

        assertThrows(IllegalStateException.class, () -> queue.drain(
                MapPixelQueue.UNLIMITED,
                (mapId, pixels) -> {
                    if (mapId == 1 && failSecondOnce[0]) {
                        failSecondOnce[0] = false;
                        throw new IllegalStateException("simulated packet failure");
                    }
                    delivered.add(Integer.valueOf(mapId));
                }
        ));

        assertEquals(2, queue.pendingCount());
        assertTrue(queue.wasSent(0));
        assertFalse(queue.wasSent(1));
        assertEquals(2, queue.drain(MapPixelQueue.UNLIMITED, sender(delivered)));
        assertEquals(mapIds(3), delivered);
    }

    @Test
    void validatesWholeBatchBeforeChangingQueue() {
        MapPixelQueue queue = new MapPixelQueue();
        List<byte[]> invalid = tiles(2);
        invalid.set(1, new byte[10]);

        assertThrows(IllegalArgumentException.class, () -> queue.enqueueAll(mapIds(2), invalid));
        assertEquals(0, queue.pendingCount());
        assertThrows(IllegalArgumentException.class, () -> queue.drain(0, sender(new ArrayList<Integer>())));
        assertThrows(IllegalArgumentException.class, () -> queue.drain(-2, sender(new ArrayList<Integer>())));
    }

    private static MapPixelQueue.Sender sender(final List<Integer> delivered) {
        return new MapPixelQueue.Sender() {
            @Override
            public void send(int mapId, byte[] pixels) {
                delivered.add(Integer.valueOf(mapId));
            }
        };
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
