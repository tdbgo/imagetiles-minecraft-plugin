package kr.playcity.imagetiles.core;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ImageTiler {
    public static final int TILE_SIZE = 128;

    public List<BufferedImage> tile(
            BufferedImage source,
            GridSize grid,
            FitMode fitMode,
            int backgroundArgb
    ) {
        final List<BufferedImage> tiles = new ArrayList<BufferedImage>(grid.getTileCount());
        forEachTile(source, grid, fitMode, backgroundArgb, new TileConsumer() {
            @Override
            public void accept(BufferedImage tile) {
                tiles.add(tile);
            }
        });
        return Collections.unmodifiableList(tiles);
    }

    public void forEachTile(
            BufferedImage source,
            GridSize grid,
            FitMode fitMode,
            int backgroundArgb,
            TileConsumer consumer
    ) {
        if (source == null || grid == null || fitMode == null || consumer == null) {
            throw new IllegalArgumentException("source, grid, fit mode, and consumer are required");
        }

        int targetWidth = Math.multiplyExact(grid.getColumns(), TILE_SIZE);
        int targetHeight = Math.multiplyExact(grid.getRows(), TILE_SIZE);
        DrawBounds bounds = drawBounds(source, targetWidth, targetHeight, fitMode);

        for (int row = 0; row < grid.getRows(); row++) {
            for (int column = 0; column < grid.getColumns(); column++) {
                BufferedImage tile = new BufferedImage(TILE_SIZE, TILE_SIZE, BufferedImage.TYPE_INT_ARGB);
                Graphics2D tileGraphics = tile.createGraphics();
                try {
                    tileGraphics.setComposite(AlphaComposite.Src);
                    tileGraphics.setColor(new Color(backgroundArgb, true));
                    tileGraphics.fillRect(0, 0, TILE_SIZE, TILE_SIZE);
                    tileGraphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    tileGraphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                    tileGraphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int offsetX = bounds.x - column * TILE_SIZE;
                    int offsetY = bounds.y - row * TILE_SIZE;
                    tileGraphics.drawImage(source, offsetX, offsetY, bounds.width, bounds.height, null);
                } finally {
                    tileGraphics.dispose();
                }
                consumer.accept(tile);
            }
        }
    }

    public interface TileConsumer {
        void accept(BufferedImage tile);
    }

    private static DrawBounds drawBounds(
            BufferedImage source,
            int targetWidth,
            int targetHeight,
            FitMode fitMode
    ) {
        if (fitMode == FitMode.STRETCH) {
            return new DrawBounds(0, 0, targetWidth, targetHeight);
        }
        double widthScale = (double) targetWidth / source.getWidth();
        double heightScale = (double) targetHeight / source.getHeight();
        double scale = fitMode == FitMode.CONTAIN
                ? Math.min(widthScale, heightScale)
                : Math.max(widthScale, heightScale);
        int drawWidth = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int drawHeight = Math.max(1, (int) Math.round(source.getHeight() * scale));
        return new DrawBounds(
                (targetWidth - drawWidth) / 2,
                (targetHeight - drawHeight) / 2,
                drawWidth,
                drawHeight
        );
    }

    private static final class DrawBounds {
        private final int x;
        private final int y;
        private final int width;
        private final int height;

        private DrawBounds(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }
    }
}
