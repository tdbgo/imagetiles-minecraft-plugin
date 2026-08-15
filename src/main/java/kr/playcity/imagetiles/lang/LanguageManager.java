package kr.playcity.imagetiles.lang;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import kr.playcity.imagetiles.compat.BukkitCompatibility;
import kr.playcity.imagetiles.config.PluginSettings;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class LanguageManager {
    private static final String[] BUNDLED_LOCALES = {"en_US", "ko_KR"};

    private final BukkitCompatibility compatibility;
    private final PluginSettings settings;
    private final Map<String, YamlConfiguration> languages;
    private final String defaultLocale;
    private final String fallbackLocale;

    public LanguageManager(
            JavaPlugin plugin,
            BukkitCompatibility compatibility,
            PluginSettings settings
    ) {
        this.compatibility = compatibility;
        this.settings = settings;
        Map<String, YamlConfiguration> loaded = new LinkedHashMap<String, YamlConfiguration>();
        Map<String, YamlConfiguration> bundled = new LinkedHashMap<String, YamlConfiguration>();
        for (String locale : BUNDLED_LOCALES) {
            String resource = "lang/" + locale + ".yml";
            bundled.put(normalize(locale), loadBundled(plugin, resource));
            File file = new File(plugin.getDataFolder(), resource);
            if (!file.isFile()) {
                plugin.saveResource(resource, false);
            }
        }
        File languageDirectory = new File(plugin.getDataFolder(), "lang");
        File[] files = languageDirectory.listFiles((directory, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));
        if (files != null) {
            Arrays.sort(files, (left, right) -> left.getName().compareToIgnoreCase(right.getName()));
            for (File file : files) {
                if (!file.isFile()) {
                    continue;
                }
                String name = file.getName();
                String locale = normalize(name.substring(0, name.length() - 4));
                if (locale.matches("[a-z]{2,3}(?:_[A-Z]{2,4})?")) {
                    YamlConfiguration language = YamlConfiguration.loadConfiguration(file);
                    YamlConfiguration defaults = bundled.get(locale);
                    if (defaults != null) {
                        language.setDefaults(defaults);
                    }
                    loaded.put(locale, language);
                }
            }
        }
        if (loaded.isEmpty()) {
            throw new IllegalStateException("no language files were loaded");
        }
        this.languages = Collections.unmodifiableMap(loaded);
        this.fallbackLocale = chooseConfigured(settings.getFallbackLocale(), "en_US");
        this.defaultLocale = chooseConfigured(settings.getDefaultLocale(), fallbackLocale);
    }

    public void send(CommandSender sender, String key) {
        send(sender, key, Collections.<String, String>emptyMap());
    }

    public void send(CommandSender sender, String key, Map<String, String> placeholders) {
        String prefix = text(sender, "prefix", Collections.<String, String>emptyMap());
        String value = text(sender, key, placeholders);
        String[] lines = value.split("\\n", -1);
        for (String line : lines) {
            sender.sendMessage(prefix + line);
        }
    }

    public void sendList(CommandSender sender, String key, Map<String, String> placeholders) {
        String prefix = text(sender, "prefix", Collections.<String, String>emptyMap());
        for (String line : lines(sender, key, placeholders)) {
            sender.sendMessage(prefix + line);
        }
    }

    public List<String> lines(CommandSender sender, String key, Map<String, String> placeholders) {
        String locale = localeFor(sender);
        YamlConfiguration selected = languages.get(locale);
        List<String> lines = selected.getStringList(key);
        if (lines.isEmpty() && !locale.equals(fallbackLocale)) {
            lines = languages.get(fallbackLocale).getStringList(key);
        }
        List<String> rendered = new java.util.ArrayList<String>(lines.size());
        for (String line : lines) {
            rendered.add(replace(color(line), placeholders));
        }
        return Collections.unmodifiableList(rendered);
    }

    public String text(CommandSender sender, String key, Map<String, String> placeholders) {
        String locale = localeFor(sender);
        String value = languages.get(locale).getString(key);
        if (value == null && !locale.equals(fallbackLocale)) {
            value = languages.get(fallbackLocale).getString(key);
        }
        if (value == null) {
            value = key;
        }
        return replace(color(value), placeholders);
    }

    public String localeFor(CommandSender sender) {
        if (settings.isUsePlayerLocale() && sender instanceof Player) {
            String requested = compatibility.getPlayerLocale((Player) sender);
            String matched = match(requested);
            if (matched != null) {
                return matched;
            }
        }
        return defaultLocale;
    }

    public Set<String> availableLocales() {
        return languages.keySet();
    }

    private String chooseConfigured(String requested, String fallback) {
        String matched = match(requested);
        return matched == null ? fallback : matched;
    }

    private String match(String requested) {
        if (requested == null || requested.trim().isEmpty()) {
            return null;
        }
        String normalized = normalize(requested);
        if (languages.containsKey(normalized)) {
            return normalized;
        }
        int separator = normalized.indexOf('_');
        String language = separator < 0 ? normalized : normalized.substring(0, separator);
        for (String available : languages.keySet()) {
            if (available.toLowerCase(Locale.ROOT).startsWith(language.toLowerCase(Locale.ROOT) + "_")) {
                return available;
            }
        }
        return null;
    }

    static String normalize(String locale) {
        String[] parts = locale.trim().replace('-', '_').split("_", 3);
        if (parts.length == 1) {
            return parts[0].toLowerCase(Locale.ROOT);
        }
        return parts[0].toLowerCase(Locale.ROOT) + '_' + parts[1].toUpperCase(Locale.ROOT);
    }

    private static String replace(String value, Map<String, String> placeholders) {
        String result = value;
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            result = result.replace('{' + entry.getKey() + '}', entry.getValue());
        }
        return result;
    }

    private static YamlConfiguration loadBundled(JavaPlugin plugin, String resource) {
        InputStream input = plugin.getResource(resource);
        if (input == null) {
            throw new IllegalStateException("missing bundled language resource: " + resource);
        }
        try (InputStream stream = input;
             InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        } catch (IOException exception) {
            throw new IllegalStateException("could not read bundled language resource: " + resource, exception);
        }
    }

    private static String color(String value) {
        return ChatColor.translateAlternateColorCodes('&', value);
    }
}
