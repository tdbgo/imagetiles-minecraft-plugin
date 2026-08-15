package kr.playcity.imagetiles.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LanguageManagerTest {
    @Test
    void normalizesMinecraftLocaleFormats() {
        assertEquals("ko_KR", LanguageManager.normalize("ko_kr"));
        assertEquals("en_US", LanguageManager.normalize("en-US"));
        assertEquals("ja", LanguageManager.normalize("JA"));
    }
}
