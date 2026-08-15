package kr.playcity.imagetiles.migration;

import com.andavin.images.image.CustomImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Read-only importer for the single-table SQLite format used by Images 2.5.x. */
public final class CustomImagesDatabaseReader {
    private static final int MAX_RECORDS = 10_000;
    private static final int MAX_BLOB_BYTES = 64 * 1024 * 1024;
    private static final long MAX_TOTAL_BLOB_BYTES = 512L * 1024L * 1024L;

    public Result read(Path source) throws IOException {
        Path database = source.toAbsolutePath().normalize();
        if (!Files.isRegularFile(database, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("legacy Images database is missing or is not a regular file: " + database);
        }
        rejectActiveJournal(database);
        String beforeHash = sha256(database);
        List<Entry> entries = new ArrayList<Entry>();
        try {
            Class.forName("org.sqlite.JDBC");
            String url = "jdbc:sqlite:" + database.toUri().toASCIIString() + "?mode=ro&immutable=1";
            try (Connection connection = DriverManager.getConnection(url);
                 Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA query_only=ON");
                verifyIntegrity(statement);
                verifySchema(statement);
                long totalBytes = 0L;
                try (ResultSet rows = statement.executeQuery(
                        "SELECT id, data FROM custom_images ORDER BY id")) {
                    while (rows.next()) {
                        if (entries.size() >= MAX_RECORDS) {
                            throw new IOException("legacy database exceeds the record safety limit");
                        }
                        int id = rows.getInt(1);
                        byte[] blob = rows.getBytes(2);
                        if (blob == null || blob.length < 1 || blob.length > MAX_BLOB_BYTES) {
                            throw new IOException("legacy image " + id + " has an invalid serialized size");
                        }
                        totalBytes = Math.addExact(totalBytes, blob.length);
                        if (totalBytes > MAX_TOTAL_BLOB_BYTES) {
                            throw new IOException("legacy database exceeds the serialized-byte safety limit");
                        }
                        entries.add(new Entry(id, deserialize(id, blob), sha256(blob), blob.length));
                    }
                }
            }
        } catch (ClassNotFoundException exception) {
            throw new IOException("SQLite JDBC driver is unavailable", exception);
        } catch (SQLException exception) {
            throw new IOException("unable to read the legacy Images database", exception);
        } catch (ArithmeticException exception) {
            throw new IOException("legacy database size overflow", exception);
        }
        String afterHash = sha256(database);
        if (!beforeHash.equals(afterHash)) {
            throw new IOException("legacy Images database changed while it was being read");
        }
        return new Result(database, beforeHash, Files.size(database), entries);
    }

    private static CustomImage deserialize(int id, byte[] blob) throws IOException {
        try (RestrictedLegacyObjectInputStream input = new RestrictedLegacyObjectInputStream(
                new ByteArrayInputStream(blob))) {
            Object object = input.readObject();
            if (!(object instanceof CustomImage)) {
                throw new IOException("legacy row " + id + " is not a CustomImage");
            }
            if (input.read() != -1) {
                throw new IOException("legacy row " + id + " has trailing serialized data");
            }
            return (CustomImage) object;
        } catch (ClassNotFoundException exception) {
            throw new IOException("legacy row " + id + " references an unavailable class", exception);
        } catch (RuntimeException exception) {
            throw new IOException("legacy row " + id + " cannot be deserialized safely", exception);
        }
    }

    private static void verifyIntegrity(Statement statement) throws SQLException, IOException {
        try (ResultSet result = statement.executeQuery("PRAGMA integrity_check")) {
            if (!result.next() || !"ok".equalsIgnoreCase(result.getString(1))) {
                throw new IOException("legacy Images database failed SQLite integrity_check");
            }
        }
    }

    private static void verifySchema(Statement statement) throws SQLException, IOException {
        List<String> columns = new ArrayList<String>();
        try (ResultSet result = statement.executeQuery("PRAGMA table_info(custom_images)")) {
            while (result.next()) {
                columns.add(result.getString("name") + ':' + result.getString("type").toUpperCase());
            }
        }
        if (!columns.equals(java.util.Arrays.asList("id:INTEGER", "data:BLOB"))) {
            throw new IOException("legacy Images database has an unsupported schema: " + columns);
        }
    }

    private static void rejectActiveJournal(Path database) throws IOException {
        Path wal = database.resolveSibling(database.getFileName().toString() + "-wal");
        Path journal = database.resolveSibling(database.getFileName().toString() + "-journal");
        if ((Files.isRegularFile(wal) && Files.size(wal) > 0L)
                || (Files.isRegularFile(journal) && Files.size(journal) > 0L)) {
            throw new IOException("legacy Images database has an active journal; stop Images and retry");
        }
    }

    private static String sha256(Path file) throws IOException {
        MessageDigest digest = digest();
        byte[] buffer = new byte[64 * 1024];
        try (java.io.InputStream input = Files.newInputStream(file)) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return hex(digest.digest());
    }

    private static String sha256(byte[] bytes) {
        MessageDigest digest = digest();
        return hex(digest.digest(bytes));
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder value = new StringBuilder(bytes.length * 2);
        for (byte current : bytes) {
            value.append(Character.forDigit((current >>> 4) & 0x0f, 16));
            value.append(Character.forDigit(current & 0x0f, 16));
        }
        return value.toString();
    }

    public static final class Entry {
        private final int id;
        private final CustomImage image;
        private final String blobSha256;
        private final int blobBytes;

        private Entry(int id, CustomImage image, String blobSha256, int blobBytes) {
            this.id = id;
            this.image = image;
            this.blobSha256 = blobSha256;
            this.blobBytes = blobBytes;
        }

        public int getId() { return id; }
        public CustomImage getImage() { return image; }
        public String getBlobSha256() { return blobSha256; }
        public int getBlobBytes() { return blobBytes; }
    }

    public static final class Result {
        private final Path database;
        private final String databaseSha256;
        private final long databaseBytes;
        private final List<Entry> entries;

        private Result(Path database, String databaseSha256, long databaseBytes, List<Entry> entries) {
            this.database = database;
            this.databaseSha256 = databaseSha256;
            this.databaseBytes = databaseBytes;
            this.entries = Collections.unmodifiableList(new ArrayList<Entry>(entries));
        }

        public Path getDatabase() { return database; }
        public String getDatabaseSha256() { return databaseSha256; }
        public long getDatabaseBytes() { return databaseBytes; }
        public List<Entry> getEntries() { return entries; }
    }
}
