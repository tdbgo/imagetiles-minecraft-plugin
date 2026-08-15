package kr.playcity.imagetiles.lang;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class BundledLanguageTest {
    @Test
    void bundledLanguagesExplainTheSameIntuitiveSizeContract() throws Exception {
        for (String locale : Arrays.asList("ko_KR", "en_US")) {
            String resource = "lang/" + locale + ".yml";
            InputStream input = getClass().getClassLoader().getResourceAsStream(resource);
            assertTrue(input != null, resource);
            YamlConfiguration language;
            try (InputStream stream = input;
                 InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                language = YamlConfiguration.loadConfiguration(reader);
            }
            String help = String.join("\n", language.getStringList("help.lines-v2"));
            assertTrue(help.contains("--size"), locale);
            assertTrue(help.contains("128x128"), locale);
            assertTrue(language.getString("create.success-v2", "").contains("{pixel-width}"), locale);

            YamlConfiguration existingInstallation = new YamlConfiguration();
            existingInstallation.set("help.lines", Arrays.asList("old customized help"));
            existingInstallation.setDefaults(language);
            assertTrue(
                    String.join("\n", existingInstallation.getStringList("help.lines-v2"))
                            .contains("--size"),
                    locale
            );
        }
    }
}
