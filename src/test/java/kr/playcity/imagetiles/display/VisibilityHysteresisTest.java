package kr.playcity.imagetiles.display;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VisibilityHysteresisTest {
    @Test
    void avoidsChurnBetweenShowAndHideBoundaries() {
        VisibilityHysteresis visibility = new VisibilityHysteresis(64.0D, 80.0D);

        assertFalse(visibility.shouldBeVisible(false, square(64.01D)));
        assertTrue(visibility.shouldBeVisible(false, square(64.0D)));
        assertTrue(visibility.shouldBeVisible(true, square(72.0D)));
        assertTrue(visibility.shouldBeVisible(true, square(80.0D)));
        assertFalse(visibility.shouldBeVisible(true, square(80.01D)));
    }

    @Test
    void failsClosedForInvalidDistancesAndConfiguration() {
        VisibilityHysteresis visibility = new VisibilityHysteresis(64.0D, 80.0D);

        assertFalse(visibility.shouldBeVisible(false, Double.NaN));
        assertFalse(visibility.shouldBeVisible(true, Double.POSITIVE_INFINITY));
        assertFalse(visibility.shouldBeVisible(true, -1.0D));
        assertThrows(IllegalArgumentException.class, () -> new VisibilityHysteresis(0.0D, 80.0D));
        assertThrows(IllegalArgumentException.class, () -> new VisibilityHysteresis(80.0D, 64.0D));
    }

    private static double square(double value) {
        return value * value;
    }
}
