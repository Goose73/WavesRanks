package dev.goose73.wavesranks.storage;

import dev.goose73.wavesranks.logic.TierList;
import dev.goose73.wavesranks.logic.TierRow;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * Loads and saves plugins/WavesRanks/tierlist.yml. Read and written on the
 * main thread; every command edit saves straight away.
 */
public final class TierListStore {

    /** Timestamp for the one-off v1.0.0 backup file names. */
    private static final DateTimeFormatter BACKUP_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final JavaPlugin plugin;
    private final File file;
    private TierList tierList = new TierList();

    public TierListStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "tierlist.yml");
    }

    /**
     * Copies the existing v1.0.0 config.yml + tierlist.yml into
     * plugins/WavesRanks/backups the first time v1.1.0 runs. Call BEFORE
     * {@link #load()} on enable. Never throws: IO problems become warnings.
     */
    public void backupV1() {
        try {
            File dataFolder = plugin.getDataFolder();
            File backups = new File(dataFolder, "backups");

            File[] existing = backups.listFiles();
            if (existing != null) {
                for (File candidate : existing) {
                    if (candidate.getName().startsWith("tierlist-v1.0.0-")) {
                        return; // already backed up once
                    }
                }
            }
            if (!backups.isDirectory() && !backups.mkdirs()) {
                plugin.getLogger().warning("Could not create the backups folder - v1.0.0 backup skipped.");
                return;
            }

            String stamp = BACKUP_STAMP.format(LocalDateTime.now());
            int copied = 0;
            File tierlist = new File(dataFolder, "tierlist.yml");
            if (tierlist.isFile()) {
                Files.copy(tierlist.toPath(), new File(backups, "tierlist-v1.0.0-" + stamp + ".yml").toPath());
                copied++;
            }
            File config = new File(dataFolder, "config.yml");
            if (config.isFile()) {
                Files.copy(config.toPath(), new File(backups, "config-v1.0.0-" + stamp + ".yml").toPath());
                copied++;
            }
            plugin.getLogger().info("Backed up the v1.0.0 files to plugins/WavesRanks/backups: "
                    + copied + " file(s) with stamp " + stamp + ".");
        } catch (Exception ex) {
            plugin.getLogger().warning("Could not back up the v1.0.0 files: " + ex.getMessage());
        }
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

        // v1.0.0 -> v1.1.0: old High E / Low E rows load back as custom rows.
        // Their players are never reassigned - they stay in a grey row until an
        // operator moves them with /ranks set or /ranks remove.
        List<TierRow> legacy = tierList.removedLegacyRows();
        if (!legacy.isEmpty()) {
            for (TierRow row : legacy) {
                List<String> players = row.players();
                if (!players.isEmpty()) {
                    plugin.getLogger().warning("tierlist.yml: '" + row.name()
                            + "' is no longer a tier in v1.1.0 (the old E tiers were removed). Keeping "
                            + players.size() + " player(s) as a grey row for manual reassignment: "
                            + String.join(", ", players)
                            + ". Move them with /ranks set or /ranks remove.");
                }
            }
            tierList.removeEmptyLegacyRows();
            save();
            plugin.getLogger().info("Upgraded tierlist.yml to the v1.1.0 layout (old High E / Low E are handled above).");
        }

        plugin.getLogger().info("Tierlist loaded: " + tierList.allPlayers().size() + " player(s) across "
                + tierList.rows().size() + " tier(s)"
                + (result.warnings().isEmpty() ? "" : ", " + result.warnings().size() + " warning(s)"));
    }

    /** Writes the current tier list back with canonical names and order. */
    public void save() {
        tierList.removeEmptyLegacyRows();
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
