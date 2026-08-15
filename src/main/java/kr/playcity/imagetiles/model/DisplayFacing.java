package kr.playcity.imagetiles.model;

import java.util.Locale;

/** The face normal and tile-plane orientation of a virtual image display. */
public enum DisplayFacing {
    NORTH(-1, 0, 0, 0, 1, 0, 2, 2),
    SOUTH(1, 0, 0, 0, 1, 0, 0, 3),
    EAST(0, 0, -1, 0, 1, 0, 3, 5),
    WEST(0, 0, 1, 0, 1, 0, 1, 4),
    UP(1, 0, 0, 0, 0, -1, -1, 1),
    DOWN(1, 0, 0, 0, 0, 1, -1, 0);

    private final int baseColumnX;
    private final int baseColumnY;
    private final int baseColumnZ;
    private final int baseRowUpX;
    private final int baseRowUpY;
    private final int baseRowUpZ;
    private final int legacyPacketDirection;
    private final int modernPacketDirection;

    DisplayFacing(
            int baseColumnX,
            int baseColumnY,
            int baseColumnZ,
            int baseRowUpX,
            int baseRowUpY,
            int baseRowUpZ,
            int legacyPacketDirection,
            int modernPacketDirection
    ) {
        this.baseColumnX = baseColumnX;
        this.baseColumnY = baseColumnY;
        this.baseColumnZ = baseColumnZ;
        this.baseRowUpX = baseRowUpX;
        this.baseRowUpY = baseRowUpY;
        this.baseRowUpZ = baseRowUpZ;
        this.legacyPacketDirection = legacyPacketDirection;
        this.modernPacketDirection = modernPacketDirection;
    }

    public static DisplayFacing fromPlayerYaw(float yaw) {
        float normalized = yaw % 360.0F;
        if (normalized < 0.0F) {
            normalized += 360.0F;
        }
        if (normalized < 45.0F || normalized >= 315.0F) {
            return NORTH;
        }
        if (normalized < 135.0F) {
            return EAST;
        }
        if (normalized < 225.0F) {
            return SOUTH;
        }
        return WEST;
    }

    public static DisplayFacing parse(String value) {
        if (value == null) {
            throw new IllegalArgumentException("facing is missing");
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("facing must be north, south, east, west, up, or down");
        }
    }

    public boolean isHorizontal() {
        return this == UP || this == DOWN;
    }

    public boolean supportsLegacyPacketDirection() {
        return legacyPacketDirection >= 0;
    }

    public int packetDirection(boolean legacyPre113) {
        if (legacyPre113 && legacyPacketDirection < 0) {
            throw new IllegalStateException("horizontal item frames require Minecraft 1.13 or newer");
        }
        return legacyPre113 ? legacyPacketDirection : modernPacketDirection;
    }

    /** Returns the legacy CustomImages-compatible quarter-turn for a horizontal face. */
    public int horizontalRotation(DisplayFacing viewFacing) {
        if (!isHorizontal() || viewFacing == null || viewFacing.isHorizontal()) {
            return 0;
        }
        if (this == UP) {
            switch (viewFacing) {
                case SOUTH:
                    return 0;
                case WEST:
                    return 1;
                case NORTH:
                    return 2;
                case EAST:
                    return 3;
                default:
                    return 0;
            }
        }
        switch (viewFacing) {
            case SOUTH:
                return 0;
            case EAST:
                return 1;
            case NORTH:
                return 2;
            case WEST:
                return 3;
            default:
                return 0;
        }
    }

    public int columnX(int rotation) {
        return axis(rotation, true, 0);
    }

    public int columnY(int rotation) {
        return axis(rotation, true, 1);
    }

    public int columnZ(int rotation) {
        return axis(rotation, true, 2);
    }

    public int rowUpX(int rotation) {
        return axis(rotation, false, 0);
    }

    public int rowUpY(int rotation) {
        return axis(rotation, false, 1);
    }

    public int rowUpZ(int rotation) {
        return axis(rotation, false, 2);
    }

    private int axis(int rotation, boolean column, int coordinate) {
        int normalized = normalizeRotation(rotation);
        if (!isHorizontal()) {
            if (normalized != 0) {
                throw new IllegalArgumentException("wall placements must use rotation 0");
            }
            return component(
                    column ? baseColumnX : baseRowUpX,
                    column ? baseColumnY : baseRowUpY,
                    column ? baseColumnZ : baseRowUpZ,
                    coordinate
            );
        }

        int columnX = baseColumnX;
        int columnZ = baseColumnZ;
        int rowX = baseRowUpX;
        int rowZ = baseRowUpZ;
        for (int turn = 0; turn < normalized; turn++) {
            int oldColumnX = columnX;
            int oldColumnZ = columnZ;
            int oldRowX = rowX;
            int oldRowZ = rowZ;
            if (this == UP) {
                columnX = -oldColumnZ;
                columnZ = oldColumnX;
                rowX = -oldRowZ;
                rowZ = oldRowX;
            } else {
                columnX = oldColumnZ;
                columnZ = -oldColumnX;
                rowX = oldRowZ;
                rowZ = -oldRowX;
            }
        }
        return component(column ? columnX : rowX, 0, column ? columnZ : rowZ, coordinate);
    }

    public static int normalizeRotation(int rotation) {
        if (rotation < 0 || rotation > 3) {
            throw new IllegalArgumentException("rotation must be from 0 through 3");
        }
        return rotation;
    }

    private static int component(int x, int y, int z, int coordinate) {
        switch (coordinate) {
            case 0:
                return x;
            case 1:
                return y;
            case 2:
                return z;
            default:
                throw new IllegalArgumentException("invalid coordinate");
        }
    }

    public int placementOffsetX() {
        switch (this) {
            case EAST:
                return -1;
            case WEST:
                return 1;
            default:
                return 0;
        }
    }

    public int placementOffsetY() {
        if (this == UP) {
            return -1;
        }
        if (this == DOWN) {
            return 1;
        }
        return 0;
    }

    public int placementOffsetZ() {
        switch (this) {
            case NORTH:
                return 1;
            case SOUTH:
                return -1;
            default:
                return 0;
        }
    }

    public int anchorX(double center, int columns, int rows, int rotation) {
        return roundBlock(center
                - columnX(rotation) * (columns - 1) * 0.5D
                - rowUpX(rotation) * (rows - 1) * 0.5D);
    }

    public int anchorY(double center, int columns, int rows, int rotation) {
        return roundBlock(center
                - columnY(rotation) * (columns - 1) * 0.5D
                - rowUpY(rotation) * (rows - 1) * 0.5D);
    }

    public int anchorZ(double center, int columns, int rows, int rotation) {
        return roundBlock(center
                - columnZ(rotation) * (columns - 1) * 0.5D
                - rowUpZ(rotation) * (rows - 1) * 0.5D);
    }

    public int tileX(int anchorX, int column) {
        return anchorX + columnX(0) * column;
    }

    public int tileZ(int anchorZ, int column) {
        return anchorZ + columnZ(0) * column;
    }

    public int anchorX(double center, int columns) {
        return anchorX(center, columns, 1, 0);
    }

    public int anchorZ(double center, int columns) {
        return anchorZ(center, columns, 1, 0);
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    private static int roundBlock(double value) {
        return (int) Math.floor(value + 0.5D);
    }
}
