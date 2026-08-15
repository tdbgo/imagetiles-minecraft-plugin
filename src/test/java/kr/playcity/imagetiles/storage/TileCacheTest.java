package kr.playcity.imagetiles.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import kr.playcity.imagetiles.core.GridSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TileCacheTest {
    private static final int TILE_BYTES = 128 * 128;

    @TempDir
    Path temporaryDirectory;

    @Test
    void roundTripsCompressedTiles() throws IOException {
        TileCache cache = new TileCache(temporaryDirectory);
        GridSize grid = new GridSize(2, 1);
        List<byte[]> tiles = new ArrayList<byte[]>();
        tiles.add(filled((byte) 7));
        tiles.add(filled((byte) 11));

        String file = cache.write(grid, tiles);
        TileCache.CachedTiles loaded = cache.read(file, grid);

        assertTrue(loaded.isCurrentFormat());
        assertEquals(grid, loaded.getGrid());
        assertArrayEquals(tiles.get(0), loaded.getTiles().get(0));
        assertArrayEquals(tiles.get(1), loaded.getTiles().get(1));
        assertTrue(Files.size(temporaryDirectory.resolve(file)) < 1024L);
    }

    @Test
    void reusesOneContentAddressedFileForIdenticalPixels() throws IOException {
        TileCache cache = new TileCache(temporaryDirectory);
        GridSize grid = new GridSize(1, 1);
        List<byte[]> tiles = Collections.singletonList(filled((byte) 42));

        String first = cache.write(grid, tiles);
        String second = cache.write(grid, tiles);

        assertEquals(first, second);
        try (Stream<Path> files = Files.list(temporaryDirectory)) {
            assertEquals(1L, files
                    .filter(path -> path.getFileName().toString().endsWith(".tiles"))
                    .count());
        }
    }

    @Test
    void readsLegacyCacheAndRewritesItUnderAContentKey() throws IOException {
        GridSize grid = new GridSize(1, 1);
        List<byte[]> tiles = Collections.singletonList(filled((byte) 3));
        String legacy = repeat('a', 64) + ".tiles";
        writeLegacy(temporaryDirectory.resolve(legacy), grid, tiles);
        TileCache cache = new TileCache(temporaryDirectory);

        TileCache.CachedTiles loaded = cache.read(legacy, grid);
        String compacted = cache.write(grid, loaded.getTiles());

        assertFalse(loaded.isCurrentFormat());
        assertNotEquals(legacy, compacted);
        assertTrue(cache.read(compacted, grid).isCurrentFormat());
    }

    @Test
    void rejectsCorruptCompressedPayload() throws IOException {
        TileCache cache = new TileCache(temporaryDirectory);
        GridSize grid = new GridSize(1, 1);
        String file = cache.write(grid, Collections.singletonList(filled((byte) 9)));
        Path path = temporaryDirectory.resolve(file);
        byte[] bytes = Files.readAllBytes(path);
        bytes[bytes.length - 1] ^= 0x01;
        Files.write(path, bytes);

        assertThrows(IOException.class, () -> cache.read(file, grid));
    }

    @Test
    void prunesOnlyOrphansAndAbandonedTemporaryFiles() throws IOException {
        TileCache cache = new TileCache(temporaryDirectory);
        GridSize grid = new GridSize(1, 1);
        String retained = cache.write(grid, Collections.singletonList(filled((byte) 1)));
        String orphan = cache.write(grid, Collections.singletonList(filled((byte) 2)));
        Path abandoned = temporaryDirectory.resolve(
                orphan + ".123e4567-e89b-12d3-a456-426614174000.tmp"
        );
        Files.write(abandoned, new byte[] {1, 2, 3});
        Path unrelated = temporaryDirectory.resolve("notes.txt");
        Files.write(unrelated, "keep".getBytes(StandardCharsets.UTF_8));

        TileCache.PruneResult result = cache.prune(Collections.singleton(retained));

        assertEquals(2, result.getDeletedFiles());
        assertTrue(result.getDeletedBytes() > 3L);
        assertTrue(Files.exists(temporaryDirectory.resolve(retained)));
        assertFalse(Files.exists(temporaryDirectory.resolve(orphan)));
        assertFalse(Files.exists(abandoned));
        assertTrue(Files.exists(unrelated));
    }

    @Test
    void rejectsUnsafeCacheFilename() {
        assertThrows(
                IOException.class,
                () -> new TileCache(temporaryDirectory).read("../data.yml", new GridSize(1, 1))
        );
    }

    private static void writeLegacy(Path path, GridSize grid, List<byte[]> tiles) throws IOException {
        try (DataOutputStream output = new DataOutputStream(
                new BufferedOutputStream(Files.newOutputStream(path)))) {
            output.writeInt(0x49544331);
            output.writeInt(1);
            output.writeInt(grid.getColumns());
            output.writeInt(grid.getRows());
            output.writeInt(tiles.size());
            for (byte[] tile : tiles) {
                output.writeInt(tile.length);
                output.write(tile);
            }
        }
    }

    private static byte[] filled(byte value) {
        byte[] bytes = new byte[TILE_BYTES];
        java.util.Arrays.fill(bytes, value);
        return bytes;
    }

    private static String repeat(char value, int count) {
        char[] values = new char[count];
        java.util.Arrays.fill(values, value);
        return new String(values);
    }
}
