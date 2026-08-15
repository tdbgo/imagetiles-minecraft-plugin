package kr.playcity.imagetiles.image;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Downloads a remote PNG/JPEG once into plugin-owned, content-addressed storage.
 * Connections are pinned to prevalidated public IP addresses to prevent DNS
 * rebinding from turning image imports into internal-network requests.
 */
public final class RemoteImageImporter {
    private static final Pattern IMPORT_FILE = Pattern.compile("[a-f0-9]{64}\\.(png|jpg)");
    private static final Pattern TEMP_FILE = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.download\\.tmp"
    );
    private static final int MAX_HEADER_LINE_BYTES = 8_192;
    private static final int MAX_HEADER_COUNT = 100;

    private final Path directory;
    private final UrlImportPolicy policy;
    private final long maxBytes;
    private final int maxRedirects;
    private final int connectTimeoutMillis;
    private final int readTimeoutMillis;
    private final int totalTimeoutMillis;

    public RemoteImageImporter(
            Path directory,
            boolean allowHttp,
            int maxUrlLength,
            long maxBytes,
            int maxRedirects,
            int connectTimeoutMillis,
            int readTimeoutMillis,
            int totalTimeoutMillis
    ) {
        if (maxBytes < 1L || maxRedirects < 0
                || connectTimeoutMillis < 1 || readTimeoutMillis < 1 || totalTimeoutMillis < 1) {
            throw new IllegalArgumentException("remote import limits are invalid");
        }
        this.directory = directory.toAbsolutePath().normalize();
        this.policy = new UrlImportPolicy(allowHttp, maxUrlLength);
        this.maxBytes = maxBytes;
        this.maxRedirects = maxRedirects;
        this.connectTimeoutMillis = connectTimeoutMillis;
        this.readTimeoutMillis = readTimeoutMillis;
        this.totalTimeoutMillis = totalTimeoutMillis;
    }

    public void start() throws IOException {
        Files.createDirectories(directory);
        prune(Collections.<String>emptySet(), false);
    }

    public ImportedSource importImage(String sourceUrl) throws IOException {
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(totalTimeoutMillis);
        URI original = policy.parse(sourceUrl);
        String displaySource = policy.safeDisplay(original);
        URI current = original;
        for (int redirects = 0; redirects <= maxRedirects; redirects++) {
            ensureBeforeDeadline(deadlineNanos);
            try (Response response = open(current, deadlineNanos)) {
                if (isRedirect(response.statusCode)) {
                    if (redirects == maxRedirects) {
                        throw new IOException("image URL exceeded the redirect limit");
                    }
                    String location = response.headers.get("location");
                    if (location == null || location.trim().isEmpty()) {
                        throw new IOException("image redirect has no location");
                    }
                    current = redirected(current, location);
                    continue;
                }
                if (response.statusCode != 200) {
                    throw new IOException("remote image server returned HTTP " + response.statusCode);
                }
                String contentEncoding = response.headers.get("content-encoding");
                if (contentEncoding != null && !"identity".equalsIgnoreCase(contentEncoding.trim())) {
                    throw new IOException("compressed HTTP response bodies are not accepted");
                }
                if (response.contentLength > maxBytes) {
                    throw new IOException("remote image exceeds the configured file-size limit");
                }
                return store(response.body, displaySource);
            }
        }
        throw new IOException("image URL exceeded the redirect limit");
    }

    public Path resolve(String fileName) throws IOException {
        if (fileName == null || !IMPORT_FILE.matcher(fileName).matches()) {
            throw new IOException("invalid imported image filename");
        }
        Path path = directory.resolve(fileName).toAbsolutePath().normalize();
        if (!path.startsWith(directory)
                || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("imported image file is missing");
        }
        return path;
    }

    public PruneResult prune(Set<String> retainedFileNames) throws IOException {
        return prune(retainedFileNames, true);
    }

    private PruneResult prune(Set<String> retainedFileNames, boolean deleteImports) throws IOException {
        Set<String> retained = new HashSet<String>();
        if (retainedFileNames != null) {
            for (String fileName : retainedFileNames) {
                if (fileName != null && IMPORT_FILE.matcher(fileName).matches()) {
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
                boolean abandonedTemporary = TEMP_FILE.matcher(fileName).matches();
                boolean orphanImport = deleteImports
                        && IMPORT_FILE.matcher(fileName).matches()
                        && !retained.contains(fileName);
                if (!abandonedTemporary && !orphanImport) {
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
                        failure = new IOException("one or more imported image files could not be pruned");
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

    private Response open(URI uri, long deadlineNanos) throws IOException {
        ensureBeforeDeadline(deadlineNanos);
        InetAddress[] addresses = policy.resolveSafeAddresses(uri);
        ensureBeforeDeadline(deadlineNanos);
        IOException failure = null;
        for (InetAddress address : addresses) {
            try {
                return open(uri, address, deadlineNanos);
            } catch (IOException exception) {
                if (failure == null) {
                    failure = new IOException("remote image connection failed");
                }
                failure.addSuppressed(exception);
            }
        }
        throw failure == null ? new IOException("remote image connection failed") : failure;
    }

    private Response open(URI uri, InetAddress address, long deadlineNanos) throws IOException {
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        int port = uri.getPort() >= 0 ? uri.getPort() : ("https".equals(scheme) ? 443 : 80);
        String host = uri.getHost();
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }

        Socket raw = new Socket();
        Socket connected = raw;
        try {
            raw.connect(
                    new InetSocketAddress(address, port),
                    boundedTimeout(deadlineNanos, connectTimeoutMillis)
            );
            raw.setSoTimeout(boundedTimeout(deadlineNanos, readTimeoutMillis));
            if ("https".equals(scheme)) {
                SSLSocket secure = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                        .createSocket(raw, host, port, true);
                SSLParameters parameters = secure.getSSLParameters();
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                secure.setSSLParameters(parameters);
                secure.setSoTimeout(boundedTimeout(deadlineNanos, readTimeoutMillis));
                secure.startHandshake();
                connected = secure;
            }

            writeRequest(connected, uri, host, port);
            ensureBeforeDeadline(deadlineNanos);
            return readResponse(connected, deadlineNanos, readTimeoutMillis);
        } catch (SocketTimeoutException exception) {
            closeQuietly(connected);
            throw new IOException("remote image connection timed out", exception);
        } catch (IOException exception) {
            closeQuietly(connected);
            throw exception;
        } catch (RuntimeException exception) {
            closeQuietly(connected);
            throw exception;
        }
    }

    private static void writeRequest(Socket socket, URI uri, String host, int port) throws IOException {
        URI ascii = URI.create(uri.toASCIIString());
        String path = ascii.getRawPath();
        String target = path == null || path.isEmpty() ? "/" : path;
        if (ascii.getRawQuery() != null) {
            target += "?" + ascii.getRawQuery();
        }
        String hostHeader = host.indexOf(':') >= 0 ? "[" + host + "]" : host;
        boolean defaultPort = ("https".equalsIgnoreCase(uri.getScheme()) && port == 443)
                || ("http".equalsIgnoreCase(uri.getScheme()) && port == 80);
        if (!defaultPort) {
            hostHeader += ":" + port;
        }
        String request = "GET " + target + " HTTP/1.1\r\n"
                + "Host: " + hostHeader + "\r\n"
                + "User-Agent: ImageTiles/1\r\n"
                + "Accept: image/png,image/jpeg;q=0.9,*/*;q=0.1\r\n"
                + "Accept-Encoding: identity\r\n"
                + "Connection: close\r\n\r\n";
        OutputStream output = socket.getOutputStream();
        output.write(request.getBytes(StandardCharsets.US_ASCII));
        output.flush();
    }

    private static Response readResponse(
            Socket socket,
            long deadlineNanos,
            int readTimeoutMillis
    ) throws IOException {
        BufferedInputStream input = new BufferedInputStream(new DeadlineInputStream(
                socket.getInputStream(),
                socket,
                deadlineNanos,
                readTimeoutMillis
        ));
        String statusLine = readLine(input);
        String[] statusParts = statusLine.split(" ", 3);
        if (statusParts.length < 2 || !statusParts[0].startsWith("HTTP/1.")) {
            throw new IOException("remote image server returned an invalid HTTP response");
        }
        final int statusCode;
        try {
            statusCode = Integer.parseInt(statusParts[1]);
        } catch (NumberFormatException exception) {
            throw new IOException("remote image server returned an invalid HTTP status", exception);
        }

        Map<String, String> headers = new LinkedHashMap<String, String>();
        for (int count = 0; count < MAX_HEADER_COUNT; count++) {
            String line = readLine(input);
            if (line.isEmpty()) {
                String transferEncoding = headers.get("transfer-encoding");
                String contentLengthValue = headers.get("content-length");
                if (transferEncoding != null && contentLengthValue != null) {
                    throw new IOException("remote image response has ambiguous body framing");
                }
                long contentLength = parseContentLength(contentLengthValue);
                final InputStream body;
                if (transferEncoding == null) {
                    body = contentLength >= 0L ? new FixedLengthInputStream(input, contentLength) : input;
                } else if ("chunked".equalsIgnoreCase(transferEncoding.trim())) {
                    body = new ChunkedInputStream(input);
                } else {
                    throw new IOException("remote image response uses an unsupported transfer encoding");
                }
                return new Response(
                        socket,
                        statusCode,
                        headers,
                        contentLength,
                        new DeadlineInputStream(body, socket, deadlineNanos, readTimeoutMillis)
                );
            }
            int separator = line.indexOf(':');
            if (separator < 1) {
                throw new IOException("remote image response contains an invalid header");
            }
            String name = line.substring(0, separator).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(separator + 1).trim();
            if (headers.containsKey(name)
                    && ("content-length".equals(name)
                    || "transfer-encoding".equals(name)
                    || "location".equals(name))) {
                if (!headers.get(name).equals(value)) {
                    throw new IOException("remote image response repeats a security-sensitive header");
                }
            } else {
                headers.put(name, value);
            }
        }
        throw new IOException("remote image response has too many headers");
    }

    private ImportedSource store(InputStream input, String displaySource) throws IOException {
        Files.createDirectories(directory);
        Path temporary = directory.resolve(UUID.randomUUID() + ".download.tmp");
        MessageDigest digest = sha256Digest();
        long total = 0L;
        byte[] buffer = new byte[16_384];
        try {
            try (OutputStream output = Files.newOutputStream(
                    temporary,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE
            )) {
                int read;
                while ((read = input.read(buffer)) >= 0) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new InterruptedIOException("remote image import was interrupted");
                    }
                    if (read == 0) {
                        continue;
                    }
                    if (total > maxBytes - read) {
                        throw new IOException("remote image exceeds the configured file-size limit");
                    }
                    output.write(buffer, 0, read);
                    digest.update(buffer, 0, read);
                    total += read;
                }
            }
            if (total < 1L) {
                throw new IOException("remote image is empty");
            }
            String extension = detectedExtension(temporary);
            String fileName = SafeImageLoader.hex(digest.digest()) + "." + extension;
            Path target = directory.resolve(fileName);
            moveAtomically(temporary, target);
            return new ImportedSource(target, fileName, displaySource);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private URI redirected(URI current, String location) throws IOException {
        final URI locationUri;
        try {
            locationUri = new URI(location.trim());
        } catch (URISyntaxException exception) {
            throw new IOException("image redirect location is invalid", exception);
        }
        URI resolved = current.resolve(locationUri);
        return policy.parse(resolved.toString());
    }

    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private static long parseContentLength(String value) throws IOException {
        if (value == null) {
            return -1L;
        }
        try {
            long parsed = Long.parseLong(value.trim());
            if (parsed < 0L) {
                throw new NumberFormatException("negative");
            }
            return parsed;
        } catch (NumberFormatException exception) {
            throw new IOException("remote image response has an invalid content length", exception);
        }
    }

    private static String detectedExtension(Path file) throws IOException {
        byte[] signature = new byte[8];
        int count = 0;
        try (InputStream input = Files.newInputStream(file)) {
            while (count < signature.length) {
                int read = input.read(signature, count, signature.length - count);
                if (read < 0) {
                    break;
                }
                count += read;
            }
        }
        if (count >= 8
                && (signature[0] & 0xFF) == 0x89
                && signature[1] == 'P' && signature[2] == 'N' && signature[3] == 'G'
                && signature[4] == 0x0D && signature[5] == 0x0A
                && signature[6] == 0x1A && signature[7] == 0x0A) {
            return "png";
        }
        if (count >= 2 && (signature[0] & 0xFF) == 0xFF && (signature[1] & 0xFF) == 0xD8) {
            return "jpg";
        }
        throw new IOException("remote content is not a PNG or JPEG image");
    }

    private static MessageDigest sha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static String readLine(InputStream input) throws IOException {
        byte[] bytes = new byte[MAX_HEADER_LINE_BYTES];
        int count = 0;
        while (count < bytes.length) {
            int value = input.read();
            if (value < 0) {
                throw new EOFException("remote image response ended in a header line");
            }
            if (value == '\n') {
                int length = count > 0 && bytes[count - 1] == '\r' ? count - 1 : count;
                return new String(bytes, 0, length, StandardCharsets.ISO_8859_1);
            }
            bytes[count++] = (byte) value;
        }
        throw new IOException("remote image response header line is too long");
    }

    private static void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // Best effort while preserving the original connection failure.
        }
    }

    private static int boundedTimeout(long deadlineNanos, int operationTimeoutMillis) throws IOException {
        long remainingNanos = deadlineNanos - System.nanoTime();
        if (remainingNanos <= 0L) {
            throw new SocketTimeoutException("remote image total timeout exceeded");
        }
        long remainingMillis = Math.max(1L, TimeUnit.NANOSECONDS.toMillis(remainingNanos));
        return (int) Math.min((long) operationTimeoutMillis, remainingMillis);
    }

    private static void ensureBeforeDeadline(long deadlineNanos) throws IOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException("remote image import was interrupted");
        }
        boundedTimeout(deadlineNanos, Integer.MAX_VALUE);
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

    private static final class Response implements AutoCloseable {
        private final Socket socket;
        private final int statusCode;
        private final Map<String, String> headers;
        private final long contentLength;
        private final InputStream body;

        private Response(
                Socket socket,
                int statusCode,
                Map<String, String> headers,
                long contentLength,
                InputStream body
        ) {
            this.socket = socket;
            this.statusCode = statusCode;
            this.headers = Collections.unmodifiableMap(new LinkedHashMap<String, String>(headers));
            this.contentLength = contentLength;
            this.body = body;
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    private static final class FixedLengthInputStream extends FilterInputStream {
        private long remaining;

        private FixedLengthInputStream(InputStream input, long length) {
            super(input);
            this.remaining = length;
        }

        @Override
        public int read() throws IOException {
            if (remaining == 0L) {
                return -1;
            }
            int value = super.read();
            if (value < 0) {
                throw new EOFException("remote image body is truncated");
            }
            remaining--;
            return value;
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            if (remaining == 0L) {
                return -1;
            }
            int requested = (int) Math.min((long) length, remaining);
            int read = super.read(bytes, offset, requested);
            if (read < 0) {
                throw new EOFException("remote image body is truncated");
            }
            remaining -= read;
            return read;
        }
    }

    private static final class DeadlineInputStream extends FilterInputStream {
        private final Socket socket;
        private final long deadlineNanos;
        private final int readTimeoutMillis;

        private DeadlineInputStream(
                InputStream input,
                Socket socket,
                long deadlineNanos,
                int readTimeoutMillis
        ) {
            super(input);
            this.socket = socket;
            this.deadlineNanos = deadlineNanos;
            this.readTimeoutMillis = readTimeoutMillis;
        }

        @Override
        public int read() throws IOException {
            prepareRead();
            try {
                return super.read();
            } catch (SocketTimeoutException exception) {
                throw timedOut(exception);
            }
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            prepareRead();
            try {
                return super.read(bytes, offset, length);
            } catch (SocketTimeoutException exception) {
                throw timedOut(exception);
            }
        }

        private void prepareRead() throws IOException {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedIOException("remote image import was interrupted");
            }
            socket.setSoTimeout(boundedTimeout(deadlineNanos, readTimeoutMillis));
        }

        private static IOException timedOut(SocketTimeoutException cause) {
            return new IOException("remote image download timed out", cause);
        }
    }

    private static final class ChunkedInputStream extends InputStream {
        private final InputStream input;
        private long remaining;
        private boolean finished;

        private ChunkedInputStream(InputStream input) {
            this.input = input;
        }

        @Override
        public int read() throws IOException {
            byte[] single = new byte[1];
            int read = read(single, 0, 1);
            return read < 0 ? -1 : single[0] & 0xFF;
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            if (finished) {
                return -1;
            }
            if (length == 0) {
                return 0;
            }
            if (remaining == 0L) {
                beginChunk();
                if (finished) {
                    return -1;
                }
            }
            int requested = (int) Math.min((long) length, remaining);
            int read = input.read(bytes, offset, requested);
            if (read < 0) {
                throw new EOFException("remote chunked image body is truncated");
            }
            remaining -= read;
            if (remaining == 0L) {
                requireEmptyLine();
            }
            return read;
        }

        private void beginChunk() throws IOException {
            String line = readLine(input);
            int extension = line.indexOf(';');
            String size = (extension >= 0 ? line.substring(0, extension) : line).trim();
            try {
                remaining = Long.parseLong(size, 16);
            } catch (NumberFormatException exception) {
                throw new IOException("remote image response has an invalid chunk size", exception);
            }
            if (remaining < 0L) {
                throw new IOException("remote image response has an invalid chunk size");
            }
            if (remaining == 0L) {
                for (int count = 0; count < MAX_HEADER_COUNT; count++) {
                    if (readLine(input).isEmpty()) {
                        finished = true;
                        return;
                    }
                }
                throw new IOException("remote image response has too many trailer headers");
            }
        }

        private void requireEmptyLine() throws IOException {
            if (!readLine(input).isEmpty()) {
                throw new IOException("remote image response has an invalid chunk terminator");
            }
        }
    }
}
