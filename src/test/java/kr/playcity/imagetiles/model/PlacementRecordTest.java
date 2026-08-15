package kr.playcity.imagetiles.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import kr.playcity.imagetiles.core.GridSize;
import org.junit.jupiter.api.Test;

class PlacementRecordTest {
    @Test
    void convertsTopDownImageRowsIntoBottomUpWorldCoordinates() {
        PlacementRecord record = record(DisplayFacing.SOUTH);
        GridSize grid = new GridSize(3, 2);

        assertEquals(65, record.tileY(grid, 0));
        assertEquals(64, record.tileY(grid, 1));
        assertEquals(12, record.tileX(2));
        assertEquals(20, record.tileZ(2));
        assertEquals(11.0D, record.centerX(grid));
        assertEquals(64.5D, record.centerY(grid));
    }

    @Test
    void laysFloorTilesWithoutUsingWorldEntities() {
        PlacementRecord record = record(DisplayFacing.UP, 0);
        GridSize grid = new GridSize(3, 2);

        assertEquals(10, record.tileX(grid, 0, 0));
        assertEquals(64, record.tileY(grid, 0));
        assertEquals(19, record.tileZ(grid, 0, 0));
        assertEquals(12, record.tileX(grid, 2, 1));
        assertEquals(20, record.tileZ(grid, 2, 1));
        assertEquals(11.0D, record.centerX(grid));
        assertEquals(19.5D, record.centerZ(grid));
    }

    @Test
    void rotatesCeilingTilePlaneInQuarterTurns() {
        PlacementRecord record = record(DisplayFacing.DOWN, 1);
        GridSize grid = new GridSize(3, 2);

        assertEquals(11, record.tileX(grid, 0, 0));
        assertEquals(64, record.tileY(grid, 0));
        assertEquals(20, record.tileZ(grid, 0, 0));
        assertEquals(10, record.tileX(grid, 2, 1));
        assertEquals(18, record.tileZ(grid, 2, 1));
    }

    private static PlacementRecord record(DisplayFacing facing) {
        return record(facing, 0);
    }

    private static PlacementRecord record(DisplayFacing facing, int rotation) {
        return new PlacementRecord(
                UUID.fromString("12345678-1234-1234-1234-123456789abc"),
                "Test.Image",
                UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"),
                "world",
                10,
                64,
                20,
                facing,
                rotation,
                "creator",
                1L
        );
    }
}
