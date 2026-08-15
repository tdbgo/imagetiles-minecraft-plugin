package kr.playcity.imagetiles.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.jupiter.api.Test;

class ImageTilerTest {
    @Test
    void containCentersImageWithoutStretching() {
        BufferedImage source = solid(200, 100, Color.RED);
        List<BufferedImage> tiles = new ImageTiler().tile(
                source,
                new GridSize(1, 1),
                FitMode.CONTAIN,
                0x00000000
        );

        assertEquals(1, tiles.size());
        BufferedImage tile = tiles.get(0);
        assertEquals(0, (tile.getRGB(64, 5) >>> 24) & 0xFF);
        assertTrue(((tile.getRGB(64, 64) >>> 16) & 0xFF) > 200);
    }

    @Test
    void rowMajorTileOrderIsStable() {
        BufferedImage source = new BufferedImage(256, 128, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 128; y++) {
            for (int x = 0; x < 256; x++) {
                source.setRGB(x, y, x < 128 ? Color.RED.getRGB() : Color.BLUE.getRGB());
            }
        }
        List<BufferedImage> tiles = new ImageTiler().tile(
                source,
                new GridSize(2, 1),
                FitMode.STRETCH,
                0x00000000
        );
        assertTrue(((tiles.get(0).getRGB(64, 64) >>> 16) & 0xFF) > 200);
        assertTrue((tiles.get(1).getRGB(64, 64) & 0xFF) > 200);
    }

    private static BufferedImage solid(int width, int height, Color color) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, color.getRGB());
            }
        }
        return image;
    }
}
