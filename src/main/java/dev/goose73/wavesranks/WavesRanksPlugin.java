package dev.goose73.wavesranks;

import dev.goose73.wavesranks.command.RanksCommand;
import dev.goose73.wavesranks.gui.GuiListener;
import dev.goose73.wavesranks.gui.HeadSkins;
import dev.goose73.wavesranks.gui.TierGui;
import dev.goose73.wavesranks.luckperms.SyncedPlayers;
import dev.goose73.wavesranks.luckperms.TierSync;
import dev.goose73.wavesranks.storage.ConfigManager;
import dev.goose73.wavesranks.storage.StaffTagStore;
import dev.goose73.wavesranks.storage.TierListStore;
import org.bukkit.plugin.java.JavaPlugin;

/** WavesRanks - the Waves SMP player tier list. */
public final class WavesRanksPlugin extends JavaPlugin {

    private ConfigManager configManager;
    private TierListStore store;
    private StaffTagStore staffTagStore;
    private HeadSkins heads;
    private TierGui gui;
    private SyncedPlayers synced;
    private TierSync tierSync;

    @Override
    public void onEnable() {
        configManager = new ConfigManager(this);
        configManager.reload();

        store = new TierListStore(this);
        store.backupV1();
        store.load();

        staffTagStore = new StaffTagStore(this);
        staffTagStore.load();

        heads = new HeadSkins(this);
        gui = new TierGui(this, heads);
        synced = new SyncedPlayers(this);
        synced.load();
        tierSync = new TierSync(this, synced);

        getServer().getPluginManager().registerEvents(new GuiListener(this), this);
        getServer().getPluginManager().registerEvents(tierSync, this);

        RanksCommand ranksCommand = new RanksCommand(this);
        getCommand("ranks").setExecutor(ranksCommand);
        getCommand("ranks").setTabCompleter(ranksCommand);

        // Both of these run their heavy work asynchronously.
        heads.prewarm(store.tierList().allPlayers());
        tierSync.start();

        getLogger().info("WavesRanks enabled.");
    }

    @Override
    public void onDisable() {
        if (heads != null) {
            heads.clear();
        }
        getLogger().info("WavesRanks disabled.");
    }

    /** Reloads config.yml, tierlist.yml and staff tags, then refreshes GUIs and re-syncs. */
    public void reloadEverything() {
        configManager.reload();
        store.load();
        staffTagStore.load();
        gui.refreshOpen();
        tierSync.syncAll();
    }

    public ConfigManager configManager() {
        return configManager;
    }

    public TierListStore store() {
        return store;
    }

    /** Stored staff tag assignments (owner/admin/staff/tier_tester per player). */
    public StaffTagStore staffTags() {
        return staffTagStore;
    }

    public HeadSkins heads() {
        return heads;
    }

    public TierGui gui() {
        return gui;
    }

    public TierSync tierSync() {
        return tierSync;
    }
}
