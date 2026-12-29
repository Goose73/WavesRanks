package dev.goose73.wavesranks.storage;

import dev.goose73.wavesranks.logic.TierList;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.logging.Level;

/**
 * Loads and saves plugins/WavesRanks/tierlist.yml. Read and written on the
 * main thread; every command edit saves straight away.
 */
public final class TierListStore {

    private final JavaPlugin plugin;
    private final File file;
    private TierList tierList = new TierList();

    public TierListStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "tierlist.yml");
    }

    /** (Re)reads tierlist.yml, creating it from the bundled resource if missing. */
    public void load() {
        if (!file.exists()) {
            plugin.saveResource("tierlist.yml", false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("tiers");
        Map<?, ?> map = section != null ? section.getValues(false) : Map.of();

        TierList.LoadResult result = TierList.fromSectionMap(map);
        tierList = result.list();

        for (String warning : result.warnings()) {
            plugin.getLogger().warning("tierlist.yml: " + warning);
        }
        plugin.getLogger().info("Tierlist loaded: " + tierList.allPlayers().size() + " player(s) across "
                + tierList.rows().size() + " tier(s)"
                + (result.warnings().isEmpty() ? "" : ", " + result.warnings().size() + " warning(s)"));
    }

    /** Writes the current tier list back with canonical names and order. */
    public void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("tiers", tierList.toSectionMap());
        try {
            yaml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not save tierlist.yml", ex);
        }
    }

    /** The live tier list (edits via {@link #set} helpers happen through this object). */
    public TierList tierList() {
        return tierList;
    }
}
