package dev.goose73.wavesranks.storage;

import dev.goose73.wavesranks.logic.StaffTagAssignments;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.logging.Level;

/**
 * Loads and saves plugins/WavesRanks/staff-tags.yml: which players hold
 * which staff tags. Read and written on the main thread; every command edit
 * saves straight away. Mirrors {@link TierListStore}.
 */
public final class StaffTagStore {

    private final JavaPlugin plugin;
    private final File file;
    private StaffTagAssignments assignments = new StaffTagAssignments();

    public StaffTagStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "staff-tags.yml");
    }

    /** (Re)reads staff-tags.yml; a missing file simply means nobody has a tag. */
    public void load() {
        assignments = new StaffTagAssignments();
        if (file.exists()) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            ConfigurationSection section = yaml.getConfigurationSection("players");
            Map<?, ?> map = section != null ? section.getValues(false) : Map.of();

            StaffTagAssignments.LoadResult result = StaffTagAssignments.load(map);
            assignments = result.assignments();

            for (String warning : result.warnings()) {
                plugin.getLogger().warning("staff-tags.yml: " + warning);
            }
        }
        plugin.getLogger().info("Staff tags loaded: " + assignments.allPlayers().size() + " player(s)");
    }

    /** Writes the assignments back under the root {@code players:} key. */
    public void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("players", assignments.toSectionMap());
        try {
            yaml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not save staff-tags.yml", ex);
        }
    }

    /** The live assignments (edits happen through this object, then {@link #save}). */
    public StaffTagAssignments assignments() {
        return assignments;
    }
}
