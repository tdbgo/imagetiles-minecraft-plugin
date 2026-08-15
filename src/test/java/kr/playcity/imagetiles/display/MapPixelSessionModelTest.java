package kr.playcity.imagetiles.display;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Deterministic model run over mixed placement, movement, drain, and reconnect operations. */
class MapPixelSessionModelTest {
    private static final int IMAGE_COUNT = 12;

    @Test
    void mixedTenThousandOperationSessionNeverDropsOrDuplicatesVisiblePixels() {
        MapPixelSession session = new MapPixelSession();
        List<List<Integer>> imageMapIds = new ArrayList<List<Integer>>();
        List<List<byte[]>> imageTiles = new ArrayList<List<byte[]>>();
        for (int image = 0; image < IMAGE_COUNT; image++) {
            int tileCount = 1 + image * 5;
            imageMapIds.add(mapIds(image, tileCount));
            imageTiles.add(tiles(tileCount));
        }

        int[] visiblePlacements = new int[IMAGE_COUNT];
        Set<Integer> delivered = new HashSet<Integer>();
        Random random = new Random(0x1A6E71E5L);

        for (int operation = 0; operation < 10_000; operation++) {
            int image = random.nextInt(IMAGE_COUNT);
            int action = random.nextInt(100);
            if (action < 42) {
                session.retain(imageMapIds.get(image), imageTiles.get(image));
                visiblePlacements[image]++;
            } else if (action < 72 && visiblePlacements[image] > 0) {
                session.release(imageMapIds.get(image));
                visiblePlacements[image]--;
            } else if (action < 97) {
                int budget = 1 + random.nextInt(64);
                session.drain(budget, (mapId, pixels) -> assertTrue(
                        delivered.add(Integer.valueOf(mapId)),
                        "a map ID must be delivered only once per client session"
                ));
            } else {
                session.reset();
                Arrays.fill(visiblePlacements, 0);
                delivered.clear();
            }

            if (operation % 50 == 0) {
                for (int candidate = 0; candidate < IMAGE_COUNT; candidate++) {
                    int firstMapId = imageMapIds.get(candidate).get(0).intValue();
                    assertEquals(visiblePlacements[candidate], session.visibleReferenceCount(firstMapId));
                }
                assertEquals(delivered.size(), session.sentCount());
            }
        }

        session.drain(MapPixelQueue.UNLIMITED, (mapId, pixels) -> assertTrue(
                delivered.add(Integer.valueOf(mapId)),
                "the final drain must not duplicate a map ID"
        ));
        for (int image = 0; image < IMAGE_COUNT; image++) {
            if (visiblePlacements[image] > 0) {
                assertTrue(delivered.containsAll(imageMapIds.get(image)));
            }
        }
        assertEquals(delivered.size(), session.sentCount());
    }

    private static List<Integer> mapIds(int image, int count) {
        List<Integer> values = new ArrayList<Integer>(count);
        int base = 1_900_000_000 + image * 1_000;
        for (int index = 0; index < count; index++) {
            values.add(Integer.valueOf(base + index));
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
