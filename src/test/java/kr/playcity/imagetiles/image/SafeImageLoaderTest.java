package kr.playcity.imagetiles.image;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Files;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SafeImageLoaderTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void readsSupportedImageAfterCheckingDimensions() throws IOException {
        Path source = temporaryDirectory.resolve("logo.png");
        BufferedImage image = new BufferedImage(32, 16, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, Color.RED.getRGB());
        ImageIO.write(image, "png", source.toFile());

        LoadedImage loaded = new SafeImageLoader().load(source, 1024L * 1024L, 1024L);
        assertEquals(32, loaded.getImage().getWidth());
        assertEquals(16, loaded.getImage().getHeight());
        assertEquals(64, loaded.getSha256().length());
    }

    @Test
    void rejectsPixelCountBeforeFullDecode() throws IOException {
        Path source = temporaryDirectory.resolve("large.png");
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB), "png", source.toFile());
        assertThrows(IOException.class, () -> new SafeImageLoader().load(source, 1024L * 1024L, 100L));
    }

    @Test
    void rejectsImageWhoseContentsDoNotMatchItsExtension() throws IOException {
        Path jpeg = temporaryDirectory.resolve("photo.jpg");
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "jpeg", jpeg.toFile());
        Path disguised = temporaryDirectory.resolve("photo.png");
        Files.copy(jpeg, disguised);

        assertThrows(
                IOException.class,
                () -> new SafeImageLoader().load(disguised, 1024L * 1024L, 1024L)
        );
    }

    @Test
    void subsamplesLargeSourcesBeforeFullDecode() throws IOException {
        Path source = temporaryDirectory.resolve("large-source.png");
        ImageIO.write(new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_ARGB), "png", source.toFile());
        SafeImageLoader loader = new SafeImageLoader();
        ImageDimensions dimensions = loader.inspect(source, 16L * 1024L * 1024L, 2_000_000L);

        LoadedImage loaded = loader.load(source, dimensions, 256, 256);

        assertEquals(1024, dimensions.getWidth());
        assertEquals(1024, dimensions.getHeight());
        assertEquals(256, loaded.getImage().getWidth());
        assertEquals(256, loaded.getImage().getHeight());
    }
}
