package kr.playcity.imagetiles.image;

import java.nio.file.Path;

public final class ImportedSource {
    private final Path path;
    private final String fileName;
    private final String displaySource;

    ImportedSource(Path path, String fileName, String displaySource) {
        this.path = path;
        this.fileName = fileName;
        this.displaySource = displaySource;
    }

    public Path getPath() {
        return path;
    }

    public String getFileName() {
        return fileName;
    }

    public String getDisplaySource() {
        return displaySource;
    }
}
