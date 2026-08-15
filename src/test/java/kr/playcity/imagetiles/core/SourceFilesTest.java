package kr.playcity.imagetiles.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SourceFilesTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void keepsSourcesInsideImageDirectory() {
        Path resolved = SourceFiles.resolveInside(temporaryDirectory, "signs/city logo.png");
        assertEquals(temporaryDirectory.resolve("signs/city logo.png").toAbsolutePath().normalize(), resolved);
    }

    @Test
    void rejectsTraversal() {
        assertThrows(
                IllegalArgumentException.class,
                () -> SourceFiles.resolveInside(temporaryDirectory, "../secret.png")
        );
    }
}
