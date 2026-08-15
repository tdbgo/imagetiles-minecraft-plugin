package kr.playcity.imagetiles.image;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Iterator;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.FileImageInputStream;
import javax.imageio.stream.ImageInputStream;

public final class SafeImageLoader {
    public LoadedImage load(Path path, long maxFileBytes, long maxPixels) throws IOException {
        ImageDimensions dimensions = inspect(path, maxFileBytes, maxPixels);
        return load(path, dimensions, Integer.MAX_VALUE, Integer.MAX_VALUE);
    }

    public ImageDimensions inspect(Path path, long maxFileBytes, long maxPixels) throws IOException {
        if (!Files.isRegularFile(path)) {
            throw new IOException("source file does not exist");
        }
        String extension = extension(path.getFileName().toString());
        if (!"png".equals(extension) && !"jpg".equals(extension) && !"jpeg".equals(extension)) {
            throw new IOException("unsupported image format");
        }
        long fileSize = Files.size(path);
        if (fileSize < 1L || fileSize > maxFileBytes) {
            throw new IOException("source file size is outside the configured limit");
        }

        try (ImageInputStream input = new FileImageInputStream(path.toFile())) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("no ImageIO reader accepted the source file");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                String format = normalizedFormat(reader, extension);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || (long) width * height > maxPixels) {
                    throw new IOException("source image dimensions exceed the configured limit");
                }
                return new ImageDimensions(
                        width,
                        height,
                        fileSize,
                        Files.getLastModifiedTime(path).toMillis(),
                        extension,
                        format
                );
            } finally {
                reader.dispose();
            }
        }
    }

    public LoadedImage load(
            Path path,
            ImageDimensions expected,
            int maxDecodeWidth,
            int maxDecodeHeight
    ) throws IOException {
        if (expected == null || maxDecodeWidth < 1 || maxDecodeHeight < 1) {
            throw new IllegalArgumentException("image dimensions and positive decode limits are required");
        }
        verifyUnchanged(path, expected);
        final BufferedImage image;
        try (ImageInputStream input = new FileImageInputStream(path.toFile())) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("no ImageIO reader accepted the source file");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                String format = normalizedFormat(reader, expected.getExtension());
                if (!expected.getFormat().equals(format)
                        || reader.getWidth(0) != expected.getWidth()
                        || reader.getHeight(0) != expected.getHeight()) {
                    throw new IOException("source image changed while it was being processed");
                }
                ImageReadParam parameters = reader.getDefaultReadParam();
                int subsampling = subsampling(
                        expected.getWidth(),
                        expected.getHeight(),
                        maxDecodeWidth,
                        maxDecodeHeight
                );
                if (subsampling > 1) {
                    parameters.setSourceSubsampling(subsampling, subsampling, 0, 0);
                }
                image = reader.read(0, parameters);
            } finally {
                reader.dispose();
            }
        }
        if (image == null) {
            throw new IOException("image decoder returned no image");
        }
        verifyUnchanged(path, expected);
        String checksum = sha256(path);
        verifyUnchanged(path, expected);
        return new LoadedImage(image, checksum);
    }

    private static String normalizedFormat(ImageReader reader, String extension) throws IOException {
        String format = reader.getFormatName().toLowerCase(Locale.ROOT);
        boolean png = "png".equals(format);
        boolean jpeg = "jpg".equals(format) || "jpeg".equals(format);
        if ((!png && !jpeg)
                || ("png".equals(extension) && !png)
                || (("jpg".equals(extension) || "jpeg".equals(extension)) && !jpeg)) {
            throw new IOException("image contents do not match the PNG or JPEG extension");
        }
        return png ? "png" : "jpeg";
    }

    private static int subsampling(
            int width,
            int height,
            int maxDecodeWidth,
            int maxDecodeHeight
    ) {
        int horizontal = maxDecodeWidth == Integer.MAX_VALUE
                ? 1
                : Math.max(1, ceilDiv(width, maxDecodeWidth));
        int vertical = maxDecodeHeight == Integer.MAX_VALUE
                ? 1
                : Math.max(1, ceilDiv(height, maxDecodeHeight));
        return Math.max(1, Math.min(horizontal, vertical));
    }

    private static int ceilDiv(int value, int divisor) {
        return (int) (((long) value + divisor - 1L) / divisor);
    }

    private static void verifyUnchanged(Path path, ImageDimensions expected) throws IOException {
        if (!Files.isRegularFile(path)
                || Files.size(path) != expected.getFileSize()
                || Files.getLastModifiedTime(path).toMillis() != expected.getLastModifiedMillis()) {
            throw new IOException("source image changed while it was being processed");
        }
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String sha256(Path path) throws IOException {
        final MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
        byte[] buffer = new byte[8192];
        try (InputStream input = Files.newInputStream(path)) {
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (read > 0) {
                    digest.update(buffer, 0, read);
                }
            }
        }
        return hex(digest.digest());
    }

    public static String hex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            builder.append(String.format(Locale.ROOT, "%02x", value & 0xFF));
        }
        return builder.toString();
    }
}
