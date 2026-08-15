package kr.playcity.imagetiles.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GridSizeTest {
    @Test
    void automaticGridUsesNaturalMapResolutionWhenWithinLimits() {
        assertEquals(new GridSize(3, 2), GridSize.automatic(384, 256, 16, 16, 64));
    }

    @Test
    void automaticGridPreservesShapeWhileRespectingTotalLimit() {
        GridSize grid = GridSize.automatic(1920, 1080, 16, 16, 64);
        assertTrue(grid.getTileCount() <= 64);
        assertTrue(grid.getColumns() <= 16);
        assertTrue(grid.getRows() <= 16);
        assertTrue(grid.getColumns() > grid.getRows());
    }
}
