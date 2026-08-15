package kr.playcity.imagetiles.image;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RemoteImageImporterTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void prunesOnlyKnownOrphanAndTemporaryFiles() throws IOException {
        RemoteImageImporter importer = importer();
        importer.start();
        String retained = repeat('a', 64) + ".png";
        String orphan = repeat('b', 64) + ".jpg";
        Path retainedPath = temporaryDirectory.resolve(retained);
        Path orphanPath = temporaryDirectory.resolve(orphan);
        Path temporary = temporaryDirectory.resolve("123e4567-e89b-12d3-a456-426614174000.download.tmp");
        Path unrelated = temporaryDirectory.resolve("notes.txt");
        Files.write(retainedPath, new byte[] {1});
        Files.write(orphanPath, new byte[] {2, 3});
        Files.write(temporary, new byte[] {4});
        Files.write(unrelated, "keep".getBytes(StandardCharsets.UTF_8));

        RemoteImageImporter.PruneResult result = importer.prune(Collections.singleton(retained));

        assertEquals(2, result.getDeletedFiles());
        assertTrue(Files.exists(retainedPath));
        assertFalse(Files.exists(orphanPath));
        assertFalse(Files.exists(temporary));
        assertTrue(Files.exists(unrelated));
        assertEquals(retainedPath.toAbsolutePath().normalize(), importer.resolve(retained));
    }

    @Test
    void rejectsUnsafeImportedFilenames() throws IOException {
        RemoteImageImporter importer = importer();
        importer.start();
        assertThrows(IOException.class, () -> importer.resolve("../data.yml"));
    }

    private RemoteImageImporter importer() {
        return new RemoteImageImporter(temporaryDirectory, false, 2048, 1024L, 3, 1000, 1000, 3000);
    }

    private static String repeat(char value, int count) {
        char[] values = new char[count];
        java.util.Arrays.fill(values, value);
        return new String(values);
    }
}
