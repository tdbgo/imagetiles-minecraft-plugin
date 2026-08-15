package kr.playcity.imagetiles.display;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Clientless simulation of the state transitions that normally require a player. */
class VirtualDisplayScenarioTest {
    @Test
    void largeDisplaySurvivesEntryBoundaryChurnAndReconnectWithoutPacketLoss() {
        VisibilityHysteresis visibility = new VisibilityHysteresis(64.0D, 80.0D);
        MapPixelSession pixels = new MapPixelSession();
        List<Integer> mapIds = mapIds(256);
        List<byte[]> tiles = tiles(256);
        List<Integer> delivered = new ArrayList<Integer>();

        boolean visible = visibility.shouldBeVisible(false, square(100.0D));
        assertFalse(visible);

        visible = visibility.shouldBeVisible(visible, square(63.0D));
        assertTrue(visible);
        assertEquals(256, pixels.retain(mapIds, tiles));
        assertEquals(0, pixels.retain(mapIds, tiles), "a second placement of the same image is de-duplicated");

        for (int tick = 0; tick < 4; tick++) {
            pixels.drain(64, (mapId, tile) -> delivered.add(Integer.valueOf(mapId)));
        }
        assertEquals(mapIds, delivered);

        visible = visibility.shouldBeVisible(visible, square(72.0D));
        assertTrue(visible, "movement inside the hysteresis band must not destroy and respawn packets");
        visible = visibility.shouldBeVisible(visible, square(81.0D));
        assertFalse(visible);
        assertEquals(0, pixels.release(mapIds), "one shared placement still needs the pending image");
        pixels.release(mapIds);
        visible = visibility.shouldBeVisible(visible, square(63.0D));
        assertTrue(visible);
        assertEquals(0, pixels.retain(mapIds, tiles), "same-session re-entry reuses client map pixels");

        pixels.reset();
        assertEquals(256, pixels.retain(mapIds, tiles), "reconnect or world change resends every required map");
    }

    private static List<Integer> mapIds(int count) {
        List<Integer> values = new ArrayList<Integer>(count);
        for (int index = 0; index < count; index++) {
            values.add(Integer.valueOf(1_900_000_000 + index));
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

    private static double square(double value) {
        return value * value;
    }
}
