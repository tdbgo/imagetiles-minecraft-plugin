package kr.playcity.imagetiles.image;

public final class ImageDimensions {
    private final int width;
    private final int height;
    private final long fileSize;
    private final long lastModifiedMillis;
    private final String extension;
    private final String format;

    ImageDimensions(
            int width,
            int height,
            long fileSize,
            long lastModifiedMillis,
            String extension,
            String format
    ) {
        this.width = width;
        this.height = height;
        this.fileSize = fileSize;
        this.lastModifiedMillis = lastModifiedMillis;
        this.extension = extension;
        this.format = format;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    long getFileSize() {
        return fileSize;
    }

    long getLastModifiedMillis() {
        return lastModifiedMillis;
    }

    String getExtension() {
        return extension;
    }

    String getFormat() {
        return format;
    }
}
