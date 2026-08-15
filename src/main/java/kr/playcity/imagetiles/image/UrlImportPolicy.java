package kr.playcity.imagetiles.image;

import java.io.IOException;
import java.net.IDN;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;

/** Validates remote image locations before any socket is opened. */
public final class UrlImportPolicy {
    private final boolean allowHttp;
    private final int maxUrlLength;

    public UrlImportPolicy(boolean allowHttp, int maxUrlLength) {
        if (maxUrlLength < 64) {
            throw new IllegalArgumentException("maximum URL length must be at least 64");
        }
        this.allowHttp = allowHttp;
        this.maxUrlLength = maxUrlLength;
    }

    public URI parse(String value) throws IOException {
        if (value == null || value.trim().isEmpty()) {
            throw new IOException("image URL is required");
        }
        String input = value.trim();
        if (input.length() > maxUrlLength) {
            throw new IOException("image URL exceeds the configured length limit");
        }
        final URI uri;
        try {
            uri = new URI(input);
        } catch (URISyntaxException exception) {
            throw new IOException("image URL is invalid", exception);
        }
        String scheme = uri.getScheme();
        if (scheme == null) {
            throw new IOException("image URL has no scheme");
        }
        String normalizedScheme = scheme.toLowerCase(Locale.ROOT);
        if (!"https".equals(normalizedScheme) && !(allowHttp && "http".equals(normalizedScheme))) {
            throw new IOException(allowHttp
                    ? "only HTTP and HTTPS image URLs are allowed"
                    : "only HTTPS image URLs are allowed");
        }
        if (uri.getRawUserInfo() != null) {
            throw new IOException("image URL must not contain credentials");
        }
        if (uri.getRawFragment() != null) {
            throw new IOException("image URL must not contain a fragment");
        }
        String host = normalizedHost(uri);
        if (host.isEmpty()) {
            throw new IOException("image URL has no valid host");
        }
        int port = uri.getPort();
        if (port < -1 || port == 0 || port > 65_535) {
            throw new IOException("image URL has an invalid port");
        }
        return uri;
    }

    public InetAddress[] resolveSafeAddresses(URI uri) throws IOException {
        String host = normalizedHost(uri);
        final InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException exception) {
            throw new IOException("image host could not be resolved", exception);
        }
        if (addresses.length == 0) {
            throw new IOException("image host resolved to no addresses");
        }
        for (InetAddress address : addresses) {
            if (isBlockedAddress(address)) {
                throw new IOException("image URL resolves to a private or reserved network");
            }
        }
        return addresses;
    }

    public String safeDisplay(URI uri) throws IOException {
        StringBuilder display = new StringBuilder();
        display.append(uri.getScheme().toLowerCase(Locale.ROOT)).append("://");
        String host = normalizedHost(uri);
        if (host.indexOf(':') >= 0) {
            display.append('[').append(host).append(']');
        } else {
            display.append(host);
        }
        if (uri.getPort() >= 0) {
            display.append(':').append(uri.getPort());
        }
        String path = uri.getRawPath();
        display.append(path == null || path.isEmpty() ? "/" : path);
        if (uri.getRawQuery() != null) {
            display.append("?[query hidden]");
        }
        return display.toString();
    }

    public static boolean isRemoteSource(String value) {
        if (value == null) {
            return false;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return normalized.startsWith("https://") || normalized.startsWith("http://");
    }

    public static boolean hasUriScheme(String value) {
        if (value == null) {
            return false;
        }
        String input = value.trim();
        if (input.length() < 2 || !isAsciiLetter(input.charAt(0))) {
            return false;
        }
        for (int index = 1; index < input.length(); index++) {
            char character = input.charAt(index);
            if (character == ':') {
                return true;
            }
            if (!isAsciiLetter(character) && !Character.isDigit(character)
                    && character != '+' && character != '-' && character != '.') {
                return false;
            }
        }
        return false;
    }

    static boolean isBlockedAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address && bytes.length == 4) {
            return isBlockedIpv4(bytes, 0);
        }
        if (address instanceof Inet6Address && bytes.length == 16) {
            int first = bytes[0] & 0xFF;
            int second = bytes[1] & 0xFF;
            if ((first & 0xFE) == 0xFC
                    || (first == 0x20 && second == 0x01
                    && (bytes[2] & 0xFF) == 0x0D && (bytes[3] & 0xFF) == 0xB8)) {
                return true;
            }
            boolean mapped = true;
            for (int index = 0; index < 10; index++) {
                mapped &= bytes[index] == 0;
            }
            mapped &= (bytes[10] & 0xFF) == 0xFF && (bytes[11] & 0xFF) == 0xFF;
            return mapped && isBlockedIpv4(bytes, 12);
        }
        return true;
    }

    private static boolean isBlockedIpv4(byte[] bytes, int offset) {
        int first = bytes[offset] & 0xFF;
        int second = bytes[offset + 1] & 0xFF;
        int third = bytes[offset + 2] & 0xFF;
        return first == 0
                || first == 10
                || first == 127
                || (first == 100 && second >= 64 && second <= 127)
                || (first == 169 && second == 254)
                || (first == 172 && second >= 16 && second <= 31)
                || (first == 192 && second == 0 && third == 0)
                || (first == 192 && second == 0 && third == 2)
                || (first == 192 && second == 168)
                || (first == 198 && (second == 18 || second == 19))
                || (first == 198 && second == 51 && third == 100)
                || (first == 203 && second == 0 && third == 113)
                || first >= 224;
    }

    private static String normalizedHost(URI uri) throws IOException {
        String host = uri.getHost();
        if (host == null || host.trim().isEmpty()) {
            throw new IOException("image URL has no valid host");
        }
        host = host.trim();
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        if (host.indexOf(':') >= 0) {
            return host.toLowerCase(Locale.ROOT);
        }
        try {
            return IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException exception) {
            throw new IOException("image URL has no valid host", exception);
        }
    }

    private static boolean isAsciiLetter(char character) {
        return (character >= 'a' && character <= 'z') || (character >= 'A' && character <= 'Z');
    }
}
