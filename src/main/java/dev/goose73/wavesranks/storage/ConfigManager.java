package dev.goose73.wavesranks.storage;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Level;

/**
 * Loads config.yml (settings + MiniMessage messages) and renders messages.
 * Templates may contain {token} placeholders which are replaced (as raw
 * MiniMessage text) before parsing.
 */
public final class ConfigManager {

    private final JavaPlugin plugin;
    private YamlConfiguration config;

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** (Re)loads config.yml from disk, using the bundled resource as defaults. */
    public void reload() {
        File file = new File(plugin.getDataFolder(), "config.yml");
        if (!file.exists()) {
            plugin.saveDefaultConfig();
        }
        config = YamlConfiguration.loadConfiguration(file);

        YamlConfiguration defaults = null;
        try (InputStream stream = plugin.getResource("config.yml")) {
            if (stream != null) {
                defaults = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(stream, StandardCharsets.UTF_8));
            }
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Could not read bundled config defaults", ex);
        }
        if (defaults != null) {
            config.setDefaults(defaults);
        }
    }

    // ---------------------------------------------------------------- settings

    /** Max players allowed in the S tier (0 or less = unlimited). */
    public int sTierMax() {
        return config.getInt("s-tier-max", 3);
    }

    /** GUI window title (MiniMessage). */
    public Component guiTitle() {
        String template = config.getString("gui.title", "<dark_gray>Waves SMP <gray>- <white>Tierlist");
        return MiniMessage.miniMessage().deserialize(template.replace("\\n", "\n"));
    }

    // --------------------------------------------------------------- luckperms

    public boolean luckPermsEnabled() {
        return config.getBoolean("luckperms.enabled", true);
    }

    /** "prefix" or "suffix" (anything else falls back to prefix). */
    public String luckPermsMode() {
        String mode = config.getString("luckperms.mode", "prefix");
        return "suffix".equalsIgnoreCase(mode) ? "suffix" : "prefix";
    }

    public int luckPermsPriority() {
        return config.getInt("luckperms.priority", 1000);
    }

    public String luckPermsPrefixFormat() {
        return config.getString("luckperms.prefix-format", "&#{hex}[{tier}] &r");
    }

    public String luckPermsSuffixFormat() {
        return config.getString("luckperms.suffix-format", " &r&#{hex}[{tier}]");
    }

    // ---------------------------------------------------------------- messages

    /** Renders a message template without the prefix (title/footer style). */
    public Component component(String key, String... replacements) {
        return render(template(key), replacements);
    }

    /** Renders a message template with the configured prefix. */
    public Component message(String key, String... replacements) {
        String prefix = config.getString("messages.prefix", "");
        return render(prefix + template(key), replacements);
    }

    /** Sends a prefixed message. */
    public void send(CommandSender sender, String key, String... replacements) {
        sender.sendMessage(message(key, replacements));
    }

    /** Sends an unprefixed message (tier list header/footer). */
    public void sendRaw(CommandSender sender, String key, String... replacements) {
        sender.sendMessage(component(key, replacements));
    }

    /** The raw MiniMessage template for a message key (for embedding in chat lines). */
    public String template(String key) {
        String template = config.getString("messages." + key);
        if (template == null) {
            template = "<red>Missing message: " + key;
        }
        // Config files often use literal \n inside single-quoted YAML strings.
        return template.replace("\\n", "\n");
    }

    private Component render(String template, String[] replacements) {
        // Replace longer tokens first so {tier} never clobbers {old_tier}.
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            tokens.add(replacements[i]);
        }
        tokens.sort(Comparator.comparingInt(String::length).reversed());
        for (String token : tokens) {
            for (int i = 0; i + 1 < replacements.length; i += 2) {
                if (replacements[i].equals(token)) {
                    template = template.replace("{" + token + "}", replacements[i + 1]);
                }
            }
        }
        return MiniMessage.miniMessage().deserialize(template);
    }
}
