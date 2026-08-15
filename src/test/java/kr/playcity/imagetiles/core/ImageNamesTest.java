package kr.playcity.imagetiles.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ImageNamesTest {
    @Test
    void acceptsInternationalNamesAndSafeSeparators() {
        assertTrue(ImageNames.isValid("서울-logo_01"));
    }

    @Test
    void rejectsWhitespaceAndPathSeparators() {
        assertFalse(ImageNames.isValid("city logo"));
        assertFalse(ImageNames.isValid("../logo"));
    }
}
