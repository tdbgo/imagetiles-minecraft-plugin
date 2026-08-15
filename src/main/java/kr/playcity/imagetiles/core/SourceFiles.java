package kr.playcity.imagetiles.core;

import java.nio.file.Path;

public final class SourceFiles {
    private SourceFiles() {
    }

    public static Path resolveInside(Path imageDirectory, String requestedPath) {
        if (imageDirectory == null || requestedPath == null || requestedPath.trim().isEmpty()) {
            throw new IllegalArgumentException("source path is required");
        }
        Path root = imageDirectory.toAbsolutePath().normalize();
        Path resolved = root.resolve(requestedPath.trim()).toAbsolutePath().normalize();
        if (!resolved.startsWith(root)) {
            throw new IllegalArgumentException("source path escapes the image directory");
        }
        return resolved;
    }
}
