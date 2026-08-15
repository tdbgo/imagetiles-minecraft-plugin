package kr.playcity.imagetiles.core;

import java.util.Objects;

public final class GridSize {
    private final int columns;
    private final int rows;

    public GridSize(int columns, int rows) {
        if (columns < 1 || rows < 1) {
            throw new IllegalArgumentException("grid dimensions must be positive");
        }
        this.columns = columns;
        this.rows = rows;
    }

    public int getColumns() {
        return columns;
    }

    public int getRows() {
        return rows;
    }

    public int getTileCount() {
        return Math.multiplyExact(columns, rows);
    }

    public static GridSize automatic(
            int imageWidth,
            int imageHeight,
            int maxColumns,
            int maxRows,
            int maxTiles
    ) {
        if (imageWidth < 1 || imageHeight < 1) {
            throw new IllegalArgumentException("image dimensions must be positive");
        }
        if (maxColumns < 1 || maxRows < 1 || maxTiles < 1) {
            throw new IllegalArgumentException("grid limits must be positive");
        }

        int desiredColumns = ceilDiv(imageWidth, ImageTiler.TILE_SIZE);
        int desiredRows = ceilDiv(imageHeight, ImageTiler.TILE_SIZE);
        double scale = 1.0D;
        scale = Math.min(scale, (double) maxColumns / desiredColumns);
        scale = Math.min(scale, (double) maxRows / desiredRows);
        scale = Math.min(scale, Math.sqrt((double) maxTiles / ((long) desiredColumns * desiredRows)));

        int columns = Math.max(1, (int) Math.floor(desiredColumns * scale));
        int rows = Math.max(1, (int) Math.floor(desiredRows * scale));
        columns = Math.min(columns, maxColumns);
        rows = Math.min(rows, maxRows);

        while ((long) columns * rows > maxTiles) {
            double columnPressure = (double) columns / desiredColumns;
            double rowPressure = (double) rows / desiredRows;
            if (columnPressure >= rowPressure && columns > 1) {
                columns--;
            } else if (rows > 1) {
                rows--;
            } else {
                break;
            }
        }
        return new GridSize(columns, rows);
    }

    private static int ceilDiv(int value, int divisor) {
        return (int) (((long) value + divisor - 1L) / divisor);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof GridSize)) {
            return false;
        }
        GridSize that = (GridSize) other;
        return columns == that.columns && rows == that.rows;
    }

    @Override
    public int hashCode() {
        return Objects.hash(columns, rows);
    }

    @Override
    public String toString() {
        return columns + "x" + rows;
    }
}
