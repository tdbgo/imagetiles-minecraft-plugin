package kr.playcity.imagetiles.image;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import org.junit.jupiter.api.Test;

class UrlImportPolicyTest {
    @Test
    void acceptsHttpsAndRedactsQueryFromStoredDisplayText() throws IOException {
        UrlImportPolicy policy = new UrlImportPolicy(false, 2048);
        URI uri = policy.parse("https://example.com/poster.png?token=secret");

        assertEquals("https://example.com/poster.png?[query hidden]", policy.safeDisplay(uri));
    }

    @Test
    void rejectsInsecureOrCredentialBearingUrlsByDefault() {
        UrlImportPolicy policy = new UrlImportPolicy(false, 2048);

        assertThrows(IOException.class, () -> policy.parse("http://example.com/image.png"));
        assertThrows(IOException.class, () -> policy.parse("https://user:secret@example.com/image.png"));
        assertThrows(IOException.class, () -> policy.parse("https://example.com/image.png#fragment"));
    }

    @Test
    void identifiesPrivateReservedAndPublicAddresses() throws IOException {
        assertTrue(UrlImportPolicy.isBlockedAddress(InetAddress.getByName("127.0.0.1")));
        assertTrue(UrlImportPolicy.isBlockedAddress(InetAddress.getByName("10.0.0.1")));
        assertTrue(UrlImportPolicy.isBlockedAddress(InetAddress.getByName("169.254.169.254")));
        assertTrue(UrlImportPolicy.isBlockedAddress(InetAddress.getByName("192.168.1.1")));
        assertTrue(UrlImportPolicy.isBlockedAddress(InetAddress.getByName("fc00::1")));
        assertFalse(UrlImportPolicy.isBlockedAddress(InetAddress.getByName("8.8.8.8")));
        assertThrows(
                IOException.class,
                () -> new UrlImportPolicy(false, 2048)
                        .resolveSafeAddresses(URI.create("https://127.0.0.1/image.png"))
        );
    }

    @Test
    void distinguishesRemoteSourcesAndUnsupportedSchemes() {
        assertTrue(UrlImportPolicy.isRemoteSource("HTTPS://example.com/image.png"));
        assertTrue(UrlImportPolicy.hasUriScheme("file:///etc/passwd"));
        assertFalse(UrlImportPolicy.hasUriScheme("signs/city logo.png"));
    }
}
