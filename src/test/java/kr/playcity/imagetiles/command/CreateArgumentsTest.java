package kr.playcity.imagetiles.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import kr.playcity.imagetiles.core.FitMode;
import org.junit.jupiter.api.Test;

class CreateArgumentsTest {
    @Test
    void parsesGreedyFilenameAndOptions() {
        String[] args = {"create", "logo", "city", "hall", "logo.png", "--width", "3", "--height", "2", "--fit", "cover"};
        CreateArguments parsed = CreateArguments.parse(args, 2, FitMode.CONTAIN);
        assertEquals("city hall logo.png", parsed.getSource());
        assertEquals(Integer.valueOf(3), parsed.getWidth());
        assertEquals(Integer.valueOf(2), parsed.getHeight());
        assertEquals(FitMode.COVER, parsed.getFitMode());
    }

    @Test
    void supportsAutomaticDimensions() {
        CreateArguments parsed = CreateArguments.parse(
                new String[]{"create", "logo", "logo.png"},
                2,
                FitMode.CONTAIN
        );
        assertNull(parsed.getWidth());
        assertNull(parsed.getHeight());
    }

    @Test
    void parsesIntuitiveSizeOption() {
        CreateArguments parsed = CreateArguments.parse(
                new String[]{"create", "banner", "https://example.com/banner.png", "--size", "6x3"},
                2,
                FitMode.CONTAIN
        );
        assertEquals("https://example.com/banner.png", parsed.getSource());
        assertEquals(Integer.valueOf(6), parsed.getWidth());
        assertEquals(Integer.valueOf(3), parsed.getHeight());
    }

    @Test
    void explicitAutoSizeClearsLegacyDimensions() {
        CreateArguments parsed = CreateArguments.parse(
                new String[]{"create", "logo", "logo.png", "--width", "2", "--height", "1", "--size", "auto"},
                2,
                FitMode.CONTAIN
        );
        assertNull(parsed.getWidth());
        assertNull(parsed.getHeight());
    }

    @Test
    void rejectsMalformedSize() {
        assertThrows(
                IllegalArgumentException.class,
                () -> CreateArguments.parse(
                        new String[]{"create", "logo", "logo.png", "--size", "6"},
                        2,
                        FitMode.CONTAIN
                )
        );
    }

    @Test
    void requiresWidthAndHeightTogether() {
        assertThrows(
                IllegalArgumentException.class,
                () -> CreateArguments.parse(
                        new String[]{"create", "logo", "logo.png", "--width", "2"},
                        2,
                        FitMode.CONTAIN
                )
        );
    }
}
