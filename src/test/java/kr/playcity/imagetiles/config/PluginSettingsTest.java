package kr.playcity.imagetiles.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class PluginSettingsTest {
    @Test
    void defaultsAllowLargeImagesWithinExplicitSafetyCaps() {
        PluginSettings settings = PluginSettings.load(new YamlConfiguration());

        assertEquals(64L * 1024L * 1024L, settings.getMaxFileBytes());
        assertEquals(64_000_000L, settings.getMaxSourcePixels());
        assertEquals(32, settings.getMaxColumns());
        assertEquals(32, settings.getMaxRows());
        assertEquals(256, settings.getMaxTiles());
        assertTrue(settings.isUrlImportsEnabled());
        assertFalse(settings.isAllowHttpImports());
        assertEquals(30_000, settings.getTotalTimeoutMillis());
        assertEquals(64, settings.getMapPacketsPerTick());
    }

    @Test
    void rejectsTileLimitsAboveTheImplementationBoundary() {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.set("generation.max-tiles", 1025);

        assertThrows(IllegalArgumentException.class, () -> PluginSettings.load(configuration));
    }

    @Test
    void acceptsExplicitUnlimitedMapPacketPacingButRejectsOtherNonPositiveValues() {
        YamlConfiguration unlimited = new YamlConfiguration();
        unlimited.set("display.map-packets-per-tick", -1);
        assertEquals(-1, PluginSettings.load(unlimited).getMapPacketsPerTick());

        YamlConfiguration zero = new YamlConfiguration();
        zero.set("display.map-packets-per-tick", 0);
        assertThrows(IllegalArgumentException.class, () -> PluginSettings.load(zero));

        YamlConfiguration invalidNegative = new YamlConfiguration();
        invalidNegative.set("display.map-packets-per-tick", -2);
        assertThrows(IllegalArgumentException.class, () -> PluginSettings.load(invalidNegative));
    }
}
