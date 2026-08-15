package kr.playcity.imagetiles.image;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import kr.playcity.imagetiles.config.PluginSettings;
import kr.playcity.imagetiles.core.FitMode;
import kr.playcity.imagetiles.core.GridSize;
import kr.playcity.imagetiles.core.ImageTiler;
import org.bukkit.map.MapPalette;

public final class ImageProcessor {
    private final SafeImageLoader loader;
    private final ImageTiler tiler;

    public ImageProcessor() {
        this.loader = new SafeImageLoader();
        this.tiler = new ImageTiler();
    }

    @SuppressWarnings("deprecation")
    public ProcessedImage process(
            Path source,
            Integer requestedWidth,
            Integer requestedHeight,
            FitMode fitMode,
            PluginSettings settings,
            String paletteKey
    ) throws IOException {
        ImageDimensions dimensions = loader.inspect(
                source,
                settings.getMaxFileBytes(),
                settings.getMaxSourcePixels()
        );
        GridSize grid = requestedWidth == null
                ? GridSize.automatic(
                        dimensions.getWidth(),
                        dimensions.getHeight(),
                        settings.getMaxColumns(),
                        settings.getMaxRows(),
                        settings.getMaxTiles()
                )
                : validateGrid(requestedWidth, requestedHeight, settings);
        int decodeWidth = Math.multiplyExact(grid.getColumns(), ImageTiler.TILE_SIZE * 2);
        int decodeHeight = Math.multiplyExact(grid.getRows(), ImageTiler.TILE_SIZE * 2);
        LoadedImage loaded = loader.load(source, dimensions, decodeWidth, decodeHeight);

        final List<byte[]> pixels = new ArrayList<byte[]>(grid.getTileCount());
        tiler.forEachTile(loaded.getImage(), grid, fitMode, 0x00000000, new ImageTiler.TileConsumer() {
            @Override
            public void accept(BufferedImage image) {
                byte[] encoded = MapPalette.imageToBytes(image);
                if (encoded.length != ImageTiler.TILE_SIZE * ImageTiler.TILE_SIZE) {
                    throw new IllegalStateException("map palette encoder returned an unexpected tile size");
                }
                pixels.add(encoded);
            }
        });
        return new ProcessedImage(grid, fitMode, loaded.getSha256(), pixels);
    }

    private static GridSize validateGrid(int width, int height, PluginSettings settings) {
        if (width < 1 || height < 1
                || width > settings.getMaxColumns()
                || height > settings.getMaxRows()
                || (long) width * height > settings.getMaxTiles()) {
            throw new IllegalArgumentException("requested grid exceeds the configured limit");
        }
        return new GridSize(width, height);
    }
}
