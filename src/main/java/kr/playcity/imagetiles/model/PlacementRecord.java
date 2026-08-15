package kr.playcity.imagetiles.model;

import java.util.UUID;
import kr.playcity.imagetiles.core.GridSize;
import kr.playcity.imagetiles.core.ImageNames;

public final class PlacementRecord {
    private final UUID id;
    private final String imageKey;
    private final UUID worldId;
    private final String worldName;
    private final int anchorX;
    private final int anchorY;
    private final int anchorZ;
    private final DisplayFacing facing;
    private final int rotation;
    private final String createdBy;
    private final long createdAt;

    public PlacementRecord(
            UUID id,
            String imageName,
            UUID worldId,
            String worldName,
            int anchorX,
            int anchorY,
            int anchorZ,
            DisplayFacing facing,
            String createdBy,
            long createdAt
    ) {
        this(id, imageName, worldId, worldName, anchorX, anchorY, anchorZ, facing, 0, createdBy, createdAt);
    }

    public PlacementRecord(
            UUID id,
            String imageName,
            UUID worldId,
            String worldName,
            int anchorX,
            int anchorY,
            int anchorZ,
            DisplayFacing facing,
            int rotation,
            String createdBy,
            long createdAt
    ) {
        if (id == null) {
            throw new IllegalArgumentException("placement id is missing");
        }
        if (worldId == null) {
            throw new IllegalArgumentException("world id is missing");
        }
        if (facing == null) {
            throw new IllegalArgumentException("facing is missing");
        }
        this.id = id;
        this.imageKey = ImageNames.key(imageName);
        this.worldId = worldId;
        this.worldName = required(worldName, "world name");
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.anchorZ = anchorZ;
        this.facing = facing;
        this.rotation = DisplayFacing.normalizeRotation(rotation);
        if (!facing.isHorizontal() && rotation != 0) {
            throw new IllegalArgumentException("wall placements must use rotation 0");
        }
        this.createdBy = required(createdBy, "creator");
        this.createdAt = createdAt;
    }

    private static String required(String value, String label) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(label + " is missing");
        }
        return value.trim();
    }

    public UUID getId() {
        return id;
    }

    public String getShortId() {
        return id.toString().substring(0, 8);
    }

    public String getImageKey() {
        return imageKey;
    }

    public UUID getWorldId() {
        return worldId;
    }

    public String getWorldName() {
        return worldName;
    }

    public int getAnchorX() {
        return anchorX;
    }

    public int getAnchorY() {
        return anchorY;
    }

    public int getAnchorZ() {
        return anchorZ;
    }

    public DisplayFacing getFacing() {
        return facing;
    }

    public int getRotation() {
        return rotation;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public int tileX(int column) {
        return anchorX + facing.columnX(rotation) * column;
    }

    public int tileY(GridSize grid, int topDownRow) {
        return anchorY + facing.rowUpY(rotation) * (grid.getRows() - 1 - topDownRow);
    }

    public int tileZ(int column) {
        return anchorZ + facing.columnZ(rotation) * column;
    }

    public int tileX(GridSize grid, int column, int topDownRow) {
        return anchorX
                + facing.columnX(rotation) * column
                + facing.rowUpX(rotation) * (grid.getRows() - 1 - topDownRow);
    }

    public int tileZ(GridSize grid, int column, int topDownRow) {
        return anchorZ
                + facing.columnZ(rotation) * column
                + facing.rowUpZ(rotation) * (grid.getRows() - 1 - topDownRow);
    }

    public double centerX(GridSize grid) {
        return anchorX
                + facing.columnX(rotation) * (grid.getColumns() - 1) * 0.5D
                + facing.rowUpX(rotation) * (grid.getRows() - 1) * 0.5D;
    }

    public double centerY(GridSize grid) {
        return anchorY
                + facing.columnY(rotation) * (grid.getColumns() - 1) * 0.5D
                + facing.rowUpY(rotation) * (grid.getRows() - 1) * 0.5D;
    }

    public double centerZ(GridSize grid) {
        return anchorZ
                + facing.columnZ(rotation) * (grid.getColumns() - 1) * 0.5D
                + facing.rowUpZ(rotation) * (grid.getRows() - 1) * 0.5D;
    }
}
