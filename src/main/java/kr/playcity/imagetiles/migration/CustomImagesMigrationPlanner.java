package kr.playcity.imagetiles.migration;

import com.andavin.images.image.CustomImage;
import com.andavin.images.image.CustomImageSection;
import com.andavin.images.image.SerializedLocation;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kr.playcity.imagetiles.core.GridSize;
import kr.playcity.imagetiles.model.DisplayFacing;
import org.bukkit.block.BlockFace;

/** Validates legacy section geometry and produces deterministic row-major tiles. */
public final class CustomImagesMigrationPlanner {
    private static final int TILE_BYTES = 128 * 128;

    public Plan plan(CustomImagesDatabaseReader.Result database) throws IOException {
        List<LegacyPlacement> placements = new ArrayList<LegacyPlacement>();
        int tileCount = 0;
        for (CustomImagesDatabaseReader.Entry entry : database.getEntries()) {
            LegacyPlacement placement = planEntry(entry);
            placements.add(placement);
            tileCount = Math.addExact(tileCount, placement.getGrid().getTileCount());
        }
        return new Plan(database.getDatabaseSha256(), database.getDatabaseBytes(), tileCount, placements);
    }

    private static LegacyPlacement planEntry(CustomImagesDatabaseReader.Entry entry) throws IOException {
        CustomImage image = entry.getImage();
        if (image.getLocation() == null || image.getSections() == null || image.getSections().isEmpty()) {
            throw invalid(entry, "has no location or sections");
        }
        DisplayFacing facing = facing(entry, image.getDirection());
        int rotation = -1;
        int maximumColumn = -1;
        int maximumRow = -1;
        Map<Long, byte[]> indexed = new HashMap<Long, byte[]>();
        SerializedLocation origin = image.getLocation();
        for (CustomImageSection section : image.getSections().values()) {
            if (section == null || section.getLocation() == null) {
                throw invalid(entry, "contains a section without a location");
            }
            if (section.getDirection() != image.getDirection()) {
                throw invalid(entry, "contains inconsistent section directions");
            }
            if (rotation < 0) {
                try {
                    rotation = DisplayFacing.normalizeRotation(section.getRotation());
                } catch (IllegalArgumentException exception) {
                    throw invalid(entry, "contains an unsupported rotation");
                }
            } else if (rotation != section.getRotation()) {
                throw invalid(entry, "contains inconsistent section rotations");
            }
            if (!facing.isHorizontal() && rotation != 0) {
                throw invalid(entry, "uses rotation on a wall image");
            }
            SerializedLocation location = section.getLocation();
            if (!origin.getWorldName().equals(location.getWorldName())) {
                throw invalid(entry, "spans multiple worlds");
            }
            int dx = location.getX() - origin.getX();
            int dy = location.getY() - origin.getY();
            int dz = location.getZ() - origin.getZ();
            int column = dot(dx, dy, dz, facing.columnX(rotation), facing.columnY(rotation), facing.columnZ(rotation));
            int row = dot(dx, dy, dz, -facing.rowUpX(rotation), -facing.rowUpY(rotation), -facing.rowUpZ(rotation));
            int expectedX = facing.columnX(rotation) * column - facing.rowUpX(rotation) * row;
            int expectedY = facing.columnY(rotation) * column - facing.rowUpY(rotation) * row;
            int expectedZ = facing.columnZ(rotation) * column - facing.rowUpZ(rotation) * row;
            if (column < 0 || row < 0 || dx != expectedX || dy != expectedY || dz != expectedZ) {
                throw invalid(entry, "contains non-rectangular section coordinates");
            }
            byte[] pixels = section.getPixels();
            if (pixels == null || pixels.length != TILE_BYTES) {
                throw invalid(entry, "contains a tile with an invalid pixel count");
            }
            long coordinate = ((long) row << 32) ^ (column & 0xffffffffL);
            if (indexed.put(Long.valueOf(coordinate), pixels) != null) {
                throw invalid(entry, "contains duplicate section coordinates");
            }
            maximumColumn = Math.max(maximumColumn, column);
            maximumRow = Math.max(maximumRow, row);
        }
        GridSize grid;
        try {
            grid = new GridSize(maximumColumn + 1, maximumRow + 1);
        } catch (IllegalArgumentException exception) {
            throw invalid(entry, "has invalid grid dimensions");
        }
        if (grid.getTileCount() != indexed.size() || grid.getTileCount() > 1024) {
            throw invalid(entry, "has gaps or exceeds 1024 tiles");
        }
        List<byte[]> tiles = new ArrayList<byte[]>(grid.getTileCount());
        for (int row = 0; row < grid.getRows(); row++) {
            for (int column = 0; column < grid.getColumns(); column++) {
                long coordinate = ((long) row << 32) ^ (column & 0xffffffffL);
                byte[] pixels = indexed.get(Long.valueOf(coordinate));
                if (pixels == null) {
                    throw invalid(entry, "has a missing section in its rectangle");
                }
                tiles.add(pixels);
            }
        }
        int anchorX = origin.getX() - facing.rowUpX(rotation) * (grid.getRows() - 1);
        int anchorY = origin.getY() - facing.rowUpY(rotation) * (grid.getRows() - 1);
        int anchorZ = origin.getZ() - facing.rowUpZ(rotation) * (grid.getRows() - 1);
        return new LegacyPlacement(
                entry.getId(),
                image.getImageName(),
                image.getCreator(),
                origin.getWorldName(),
                anchorX,
                anchorY,
                anchorZ,
                facing,
                rotation,
                grid,
                tiles,
                contentHash(grid, tiles),
                entry.getBlobSha256()
        );
    }

    private static DisplayFacing facing(CustomImagesDatabaseReader.Entry entry, BlockFace blockFace)
            throws IOException {
        if (blockFace == null) {
            throw invalid(entry, "has no direction");
        }
        try {
            return DisplayFacing.valueOf(blockFace.name());
        } catch (IllegalArgumentException exception) {
            throw invalid(entry, "uses unsupported direction " + blockFace);
        }
    }

    private static int dot(int ax, int ay, int az, int bx, int by, int bz) {
        return ax * bx + ay * by + az * bz;
    }

    private static String contentHash(GridSize grid, List<byte[]> tiles) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update((byte) (grid.getColumns() >>> 8));
            digest.update((byte) grid.getColumns());
            digest.update((byte) (grid.getRows() >>> 8));
            digest.update((byte) grid.getRows());
            for (byte[] tile : tiles) {
                digest.update(tile);
            }
            StringBuilder value = new StringBuilder(64);
            for (byte current : digest.digest()) {
                value.append(Character.forDigit((current >>> 4) & 0x0f, 16));
                value.append(Character.forDigit(current & 0x0f, 16));
            }
            return value.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static IOException invalid(CustomImagesDatabaseReader.Entry entry, String reason) {
        return new IOException("legacy image row " + entry.getId() + ' ' + reason);
    }

    public static final class LegacyPlacement {
        private final int legacyId;
        private final String imageName;
        private final UUID creator;
        private final String worldName;
        private final int anchorX;
        private final int anchorY;
        private final int anchorZ;
        private final DisplayFacing facing;
        private final int rotation;
        private final GridSize grid;
        private final List<byte[]> tiles;
        private final String contentSha256;
        private final String blobSha256;

        private LegacyPlacement(int legacyId, String imageName, UUID creator, String worldName,
                int anchorX, int anchorY, int anchorZ, DisplayFacing facing, int rotation,
                GridSize grid, List<byte[]> tiles, String contentSha256, String blobSha256) {
            this.legacyId = legacyId;
            this.imageName = imageName;
            this.creator = creator;
            this.worldName = worldName;
            this.anchorX = anchorX;
            this.anchorY = anchorY;
            this.anchorZ = anchorZ;
            this.facing = facing;
            this.rotation = rotation;
            this.grid = grid;
            this.tiles = Collections.unmodifiableList(new ArrayList<byte[]>(tiles));
            this.contentSha256 = contentSha256;
            this.blobSha256 = blobSha256;
        }

        public int getLegacyId() { return legacyId; }
        public String getImageName() { return imageName; }
        public UUID getCreator() { return creator; }
        public String getWorldName() { return worldName; }
        public int getAnchorX() { return anchorX; }
        public int getAnchorY() { return anchorY; }
        public int getAnchorZ() { return anchorZ; }
        public DisplayFacing getFacing() { return facing; }
        public int getRotation() { return rotation; }
        public GridSize getGrid() { return grid; }
        public List<byte[]> getTiles() { return tiles; }
        public String getContentSha256() { return contentSha256; }
        public String getBlobSha256() { return blobSha256; }
    }

    public static final class Plan {
        private final String databaseSha256;
        private final long databaseBytes;
        private final int tileCount;
        private final List<LegacyPlacement> placements;

        private Plan(String databaseSha256, long databaseBytes, int tileCount,
                List<LegacyPlacement> placements) {
            this.databaseSha256 = databaseSha256;
            this.databaseBytes = databaseBytes;
            this.tileCount = tileCount;
            this.placements = Collections.unmodifiableList(new ArrayList<LegacyPlacement>(placements));
        }

        public String getDatabaseSha256() { return databaseSha256; }
        public long getDatabaseBytes() { return databaseBytes; }
        public int getTileCount() { return tileCount; }
        public List<LegacyPlacement> getPlacements() { return placements; }
    }
}
