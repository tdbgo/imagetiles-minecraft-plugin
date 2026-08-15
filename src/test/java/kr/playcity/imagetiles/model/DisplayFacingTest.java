package kr.playcity.imagetiles.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class DisplayFacingTest {
    @Test
    void snapsPlayerYawAndFacesBackTowardsPlayer() {
        assertEquals(DisplayFacing.NORTH, DisplayFacing.fromPlayerYaw(0.0F));
        assertEquals(DisplayFacing.EAST, DisplayFacing.fromPlayerYaw(90.0F));
        assertEquals(DisplayFacing.SOUTH, DisplayFacing.fromPlayerYaw(180.0F));
        assertEquals(DisplayFacing.WEST, DisplayFacing.fromPlayerYaw(270.0F));
        assertEquals(DisplayFacing.NORTH, DisplayFacing.fromPlayerYaw(360.0F));
        assertEquals(DisplayFacing.WEST, DisplayFacing.fromPlayerYaw(-90.0F));
    }

    @Test
    void mapsPacketDirectionsAcrossTheFlatteningBoundary() {
        assertEquals(0, DisplayFacing.SOUTH.packetDirection(true));
        assertEquals(1, DisplayFacing.WEST.packetDirection(true));
        assertEquals(2, DisplayFacing.NORTH.packetDirection(true));
        assertEquals(3, DisplayFacing.EAST.packetDirection(true));

        assertEquals(2, DisplayFacing.NORTH.packetDirection(false));
        assertEquals(3, DisplayFacing.SOUTH.packetDirection(false));
        assertEquals(4, DisplayFacing.WEST.packetDirection(false));
        assertEquals(5, DisplayFacing.EAST.packetDirection(false));
    }

    @Test
    void keepsColumnsLeftToRightForTheViewer() {
        assertEquals(12, DisplayFacing.SOUTH.tileX(10, 2));
        assertEquals(8, DisplayFacing.NORTH.tileX(10, 2));
        assertEquals(18, DisplayFacing.WEST.tileZ(16, 2));
        assertEquals(14, DisplayFacing.EAST.tileZ(16, 2));
    }

    @Test
    void exposesFloorAndCeilingPacketDirectionsOnlyOnModernVersions() {
        assertEquals(1, DisplayFacing.UP.packetDirection(false));
        assertEquals(0, DisplayFacing.DOWN.packetDirection(false));
        assertThrows(IllegalStateException.class, () -> DisplayFacing.UP.packetDirection(true));
        assertThrows(IllegalStateException.class, () -> DisplayFacing.DOWN.packetDirection(true));
    }

    @Test
    void mapsPlayerYawToLegacyCompatibleHorizontalRotations() {
        assertEquals(0, DisplayFacing.UP.horizontalRotation(DisplayFacing.SOUTH));
        assertEquals(1, DisplayFacing.UP.horizontalRotation(DisplayFacing.WEST));
        assertEquals(2, DisplayFacing.UP.horizontalRotation(DisplayFacing.NORTH));
        assertEquals(3, DisplayFacing.UP.horizontalRotation(DisplayFacing.EAST));

        assertEquals(0, DisplayFacing.DOWN.horizontalRotation(DisplayFacing.SOUTH));
        assertEquals(1, DisplayFacing.DOWN.horizontalRotation(DisplayFacing.EAST));
        assertEquals(2, DisplayFacing.DOWN.horizontalRotation(DisplayFacing.NORTH));
        assertEquals(3, DisplayFacing.DOWN.horizontalRotation(DisplayFacing.WEST));
    }
}
