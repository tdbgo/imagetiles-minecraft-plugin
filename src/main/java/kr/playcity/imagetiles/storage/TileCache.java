package kr.playcity.imagetiles.storage;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;
import kr.playcity.imagetiles.core.GridSize;
import kr.playcity.imagetiles.core.ImageTiler;

/**
 * Content-addressed, compressed storage for rendered Minecraft map pixels.
 *
 * <p>Version 1 files remain readable so existing installations migrate on
 * startup. Every new write uses version 2 and is named after its grid and
 * rendered pixels, allowing different image records to share one file.</p>
 */
public final class TileCache {
    private static final int MAGIC = 0x49544331;
    private static final int LEGACY_FORMAT_VERSION = 1;
    private static final int FORMAT_VERSION = 2;
    private static final int MAX_TILES = 1024;
    private static final int TILE_BYTES = ImageTiler.TILE_SIZE * ImageTiler.TILE_SIZE;
    private static final byte[] CONTENT_KEY_DOMAIN =
            "ImageTiles tile cache v2\0".getBytes(StandardCharsets.US_ASCII);
    private static final Pattern CACHE_FILE = Pattern.compile("[a-f0-9]{64}\\.tiles");
    private static final Pattern TEMP_FILE = Pattern.compile(
            "[a-f0-9]{64}\\.tiles\\.[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.tmp"
    );

    private final Path directory;

    public TileCache(Path directory) {
        this.directory = directory.toAbsolutePath().normalize();
    }

    /**
     * Writes tiles in the current compressed format and returns their
     * content-addressed filename. An already-valid identical file is reused.
     */
    public String write(GridSize grid, List<byte[]> tiles) throws IOException {
        validateTiles(grid, tiles);
        String fileName = contentKey(grid, tiles) + ".tiles";
        Files.createDirectories(directory);
        Path target = directory.resolve(fileName);

        if (Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            try {
                CachedTiles existing = read(fileName, grid);
                if (existing.isCurrentFormat() && equalTiles(tiles, existing.getTiles())) {
                    return fileName;
                }
            } catch (IOException ignored) {
                // A corrupt content-addressed file is replaced atomically below.
            }
        }

        EncodedTiles encoded = encode(tiles);
        Path temporary = directory.resolve(fileName + "." + UUID.randomUUID() + ".tmp");
        try {
            try (DataOutputStream output = new DataOutputStream(
                    new BufferedOutputStream(Files.newOutputStream(temporary)))) {
                output.writeInt(MAGIC);
                output.writeInt(FORMAT_VERSION);
                output.writeInt(grid.getColumns());
                output.writeInt(grid.getRows());
                output.writeInt(tiles.size());
                output.writeInt(Math.multiplyExact(tiles.size(), TILE_BYTES));
                output.writeInt(encoded.compressed.length);
                output.writeLong(encoded.crc32);
                output.write(encoded.compressed);
            }
            moveAtomically(temporary, target);
            return fileName;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public CachedTiles read(String fileName, GridSize expectedGrid) throws IOException {
        Path path = resolveCacheFile(fileName);
        try (DataInputStream input = new DataInputStream(
                new BufferedInputStream(Files.newInputStream(path)))) {
            if (input.readInt() != MAGIC) {
                throw new IOException("invalid tile cache magic");
            }
            int version = input.readInt();
            if (version == LEGACY_FORMAT_VERSION) {
                return readLegacy(input, expectedGrid);
            }
            if (version != FORMAT_VERSION) {
                throw new IOException("unsupported tile cache version");
            }
            CachedTiles cached = readCompressed(input, expectedGrid);
            String expectedKey = fileName.substring(0, fileName.length() - ".tiles".length());
            if (!expectedKey.equals(contentKey(cached.getGrid(), cached.getTiles()))) {
                throw new IOException("tile cache content hash mismatch");
            }
            return cached;
        } catch (EOFException exception) {
            throw new IOException("truncated tile cache", exception);
        }
    }

    /** Deletes unreferenced cache files and abandoned atomic-write temp files. */
    public PruneResult prune(Set<String> retainedFileNames) throws IOException {
        Set<String> retained = new HashSet<String>();
        if (retainedFileNames != null) {
            for (String fileName : retainedFileNames) {
                if (fileName != null && CACHE_FILE.matcher(fileName).matches()) {
                    retained.add(fileName);
                }
            }
        }
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            return new PruneResult(0, 0L);
        }

        int deletedFiles = 0;
        long deletedBytes = 0L;
        IOException failure = null;
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
            for (Path entry : entries) {
                if (!Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                String fileName = entry.getFileName().toString();
                boolean orphan = CACHE_FILE.matcher(fileName).matches() && !retained.contains(fileName);
                boolean abandonedTemporary = TEMP_FILE.matcher(fileName).matches();
                if (!orphan && !abandonedTemporary) {
                    continue;
                }
                try {
                    long size = Files.size(entry);
                    if (Files.deleteIfExists(entry)) {
                        deletedFiles++;
                        deletedBytes += size;
                    }
                } catch (IOException exception) {
                    if (failure == null) {
                        failure = new IOException("one or more tile cache files could not be pruned");
                    }
                    failure.addSuppressed(exception);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
        return new PruneResult(deletedFiles, deletedBytes);
    }

    private CachedTiles readLegacy(DataInputStream input, GridSize expectedGrid) throws IOException {
        GridSize grid = readGridAndCount(input, expectedGrid);
        int count = grid.getTileCount();
        List<byte[]> tiles = new ArrayList<byte[]>(count);
        for (int index = 0; index < count; index++) {
            int length = input.readInt();
            if (length != TILE_BYTES) {
                throw new IOException("invalid cached tile length");
            }
            byte[] tile = new byte[length];
            input.readFully(tile);
            tiles.add(tile);
        }
        if (input.read() != -1) {
            throw new IOException("unexpected trailing cache data");
        }
        return new CachedTiles(grid, tiles, LEGACY_FORMAT_VERSION);
    }

    private CachedTiles readCompressed(DataInputStream input, GridSize expectedGrid) throws IOException {
        GridSize grid = readGridAndCount(input, expectedGrid);
        int expectedRawBytes = Math.multiplyExact(grid.getTileCount(), TILE_BYTES);
        int rawBytes = input.readInt();
        int compressedBytes = input.readInt();
        long expectedCrc32 = input.readLong();
        int maximumCompressedBytes = expectedRawBytes + (expectedRawBytes >>> 4) + 1024;
        if (rawBytes != expectedRawBytes
                || compressedBytes < 1
                || compressedBytes > maximumCompressedBytes) {
            throw new IOException("invalid compressed tile cache length");
        }

        byte[] compressed = new byte[compressedBytes];
        input.readFully(compressed);
        if (input.read() != -1) {
            throw new IOException("unexpected trailing cache data");
        }
        byte[] raw = inflate(compressed, rawBytes);
        CRC32 crc32 = new CRC32();
        crc32.update(raw);
        if (crc32.getValue() != expectedCrc32) {
            throw new IOException("tile cache checksum mismatch");
        }

        List<byte[]> tiles = new ArrayList<byte[]>(grid.getTileCount());
        for (int index = 0; index < grid.getTileCount(); index++) {
            byte[] tile = new byte[TILE_BYTES];
            System.arraycopy(raw, index * TILE_BYTES, tile, 0, TILE_BYTES);
            tiles.add(tile);
        }
        return new CachedTiles(grid, tiles, FORMAT_VERSION);
    }

    private static GridSize readGridAndCount(DataInputStream input, GridSize expectedGrid) throws IOException {
        final GridSize grid;
        try {
            grid = new GridSize(input.readInt(), input.readInt());
        } catch (IllegalArgumentException exception) {
            throw new IOException("invalid tile cache grid", exception);
        }
        int count = input.readInt();
        if (!grid.equals(expectedGrid)
                || count != grid.getTileCount()
                || count > MAX_TILES) {
            throw new IOException("tile cache grid mismatch");
        }
        return grid;
    }

    private Path resolveCacheFile(String fileName) throws IOException {
        if (fileName == null || !CACHE_FILE.matcher(fileName).matches()) {
            throw new IOException("invalid cache filename");
        }
        Path path = directory.resolve(fileName).toAbsolutePath().normalize();
        if (!path.startsWith(directory)
                || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("tile cache file is missing");
        }
        return path;
    }

    private static EncodedTiles encode(List<byte[]> tiles) throws IOException {
        CRC32 crc32 = new CRC32();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            DeflaterOutputStream compressed = new DeflaterOutputStream(bytes, deflater, 8192);
            for (byte[] tile : tiles) {
                crc32.update(tile);
                compressed.write(tile);
            }
            compressed.finish();
        } finally {
            deflater.end();
        }
        return new EncodedTiles(bytes.toByteArray(), crc32.getValue());
    }

    private static byte[] inflate(byte[] compressed, int expectedBytes) throws IOException {
        byte[] raw = new byte[expectedBytes];
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(compressed);
            int offset = 0;
            while (offset < raw.length && !inflater.finished()) {
                int read = inflater.inflate(raw, offset, raw.length - offset);
                if (read > 0) {
                    offset += read;
                } else if (inflater.needsDictionary() || inflater.needsInput()) {
                    break;
                } else {
                    throw new IOException("compressed tile cache made no progress");
                }
            }
            if (offset == raw.length && !inflater.finished()) {
                byte[] overflow = new byte[1];
                if (inflater.inflate(overflow) != 0) {
                    throw new IOException("compressed tile cache expands beyond its declared length");
                }
            }
            if (offset != raw.length || !inflater.finished() || inflater.getRemaining() != 0) {
                throw new IOException("compressed tile cache has an invalid payload length");
            }
            return raw;
        } catch (DataFormatException exception) {
            throw new IOException("invalid compressed tile cache", exception);
        } finally {
            inflater.end();
        }
    }

    private static String contentKey(GridSize grid, List<byte[]> tiles) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(CONTENT_KEY_DOMAIN);
            updateInt(digest, grid.getColumns());
            updateInt(digest, grid.getRows());
            updateInt(digest, tiles.size());
            for (byte[] tile : tiles) {
                digest.update(tile);
            }
            return hex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static void updateInt(MessageDigest digest, int value) {
        digest.update((byte) (value >>> 24));
        digest.update((byte) (value >>> 16));
        digest.update((byte) (value >>> 8));
        digest.update((byte) value);
    }

    private static String hex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            builder.append(Character.forDigit((value >>> 4) & 0x0F, 16));
            builder.append(Character.forDigit(value & 0x0F, 16));
        }
        return builder.toString();
    }

    private static void validateTiles(GridSize grid, List<byte[]> tiles) {
        if (grid == null || tiles == null || tiles.size() != grid.getTileCount()) {
            throw new IllegalArgumentException("tile count does not match grid");
        }
        if (tiles.size() > MAX_TILES) {
            throw new IllegalArgumentException("tile count exceeds cache limit");
        }
        for (byte[] tile : tiles) {
            if (tile == null || tile.length != TILE_BYTES) {
                throw new IllegalArgumentException("invalid tile byte length");
            }
        }
    }

    private static boolean equalTiles(List<byte[]> left, List<byte[]> right) {
        if (left.size() != right.size()) {
            return false;
        }
        for (int index = 0; index < left.size(); index++) {
            if (!Arrays.equals(left.get(index), right.get(index))) {
                return false;
            }
        }
        return true;
    }

    private static void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static final class CachedTiles {
        private final GridSize grid;
        private final List<byte[]> tiles;
        private final int formatVersion;

        private CachedTiles(GridSize grid, List<byte[]> tiles, int formatVersion) {
            this.grid = grid;
            this.tiles = Collections.unmodifiableList(new ArrayList<byte[]>(tiles));
            this.formatVersion = formatVersion;
        }

        public GridSize getGrid() {
            return grid;
        }

        public List<byte[]> getTiles() {
            return tiles;
        }

        public boolean isCurrentFormat() {
            return formatVersion == FORMAT_VERSION;
        }
    }

    public static final class PruneResult {
        private final int deletedFiles;
        private final long deletedBytes;

        private PruneResult(int deletedFiles, long deletedBytes) {
            this.deletedFiles = deletedFiles;
            this.deletedBytes = deletedBytes;
        }

        public int getDeletedFiles() {
            return deletedFiles;
        }

        public long getDeletedBytes() {
            return deletedBytes;
        }
    }

    private static final class EncodedTiles {
        private final byte[] compressed;
        private final long crc32;

        private EncodedTiles(byte[] compressed, long crc32) {
            this.compressed = compressed;
            this.crc32 = crc32;
        }
    }
}
