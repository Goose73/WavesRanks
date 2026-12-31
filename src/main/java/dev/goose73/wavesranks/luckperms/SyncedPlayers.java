package dev.goose73.wavesranks.luckperms;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;

/**
 * Remembers which players WavesRanks has given a tier group, stored as a
 * simple list of names in synced.yml, so players who drop off the tierlist
 * can be cleaned up later. Thread-safe: saved from the sync tasks.
 */
public final class SyncedPlayers {

    private final JavaPlugin plugin;
    private final File file;
    /** lowercase name -> name as written. */
    private final Map<String, String> names = new LinkedHashMap<>();

    public SyncedPlayers(JavaPlugin plugin) {
        this(plugin, "synced.yml");
    }

    /** Same format as {@link #SyncedPlayers(JavaPlugin)}, in the named file (e.g. {@code staff-synced.yml}). */
    public SyncedPlayers(JavaPlugin plugin, String fileName) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), fileName);
    }

    /** Reads synced.yml (missing file = nothing remembered). */
    public synchronized void load() {
        names.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String raw : yaml.getStringList("synced")) {
            if (raw != null && !raw.isBlank()) {
                names.put(raw.toLowerCase(Locale.ROOT), raw);
            }
        }
    }

    /** Snapshot of the remembered names (original case). */
    public synchronized List<String> names() {
        return new ArrayList<>(names.values());
    }

    /** True when this player was synced before. */
    public synchronized boolean contains(String name) {
        return name != null && names.containsKey(name.toLowerCase(Locale.ROOT));
    }

    /** Remembers one player as synced and saves the file. */
    public synchronized void add(String name) {
        if (name == null || name.isBlank()) {
            return;
        }
        if (names.putIfAbsent(name.toLowerCase(Locale.ROOT), name) == null) {
            save();
        }
    }

    /** Forgets one player and saves the file. */
    public synchronized void remove(String name) {
        if (name != null && names.remove(name.toLowerCase(Locale.ROOT)) != null) {
            save();
        }
    }

    /** Replaces the whole remembered set and saves the file. */
    public synchronized void replaceWith(Collection<String> newNames) {
        names.clear();
        if (newNames != null) {
            for (String name : newNames) {
                if (name != null && !name.isBlank()) {
                    names.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
                }
            }
        }
        save();
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("synced", new ArrayList<>(names.values()));
        try {
            yaml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Could not save synced.yml", ex);
        }
    }
}
