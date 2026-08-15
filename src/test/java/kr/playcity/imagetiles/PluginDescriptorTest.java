package kr.playcity.imagetiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.PluginDescriptionFile;
import org.junit.jupiter.api.Test;

class PluginDescriptorTest {
    @Test
    void descriptorIsAcceptedByThe112ApiParser() throws Exception {
        InputStream resource = getClass().getClassLoader().getResourceAsStream("plugin.yml");
        assertNotNull(resource);
        try (InputStream input = resource) {
            PluginDescriptionFile description = new PluginDescriptionFile(input);
            assertEquals("ImageTiles", description.getName());
            assertEquals("kr.playcity.imagetiles.ImageTilesPlugin", description.getMain());
            assertEquals(1, description.getDepend().size());
            assertEquals("BKCommonLib", description.getDepend().get(0));
        }
        InputStream yamlResource = getClass().getClassLoader().getResourceAsStream("plugin.yml");
        assertNotNull(yamlResource);
        try (InputStream input = yamlResource;
             InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(reader);
            assertEquals("op", yaml.getString("permissions.imagetiles.create.url.default"));
            assertEquals(true, yaml.getBoolean("permissions.imagetiles.admin.children.imagetiles.create.url"));
        }
    }
}
