package dev.goose73.wavesranks.luckperms;

import dev.goose73.wavesranks.WavesRanksPlugin;
import dev.goose73.wavesranks.logic.PlayerNames;
import dev.goose73.wavesranks.logic.Tier;
import dev.goose73.wavesranks.logic.TierList;
import dev.goose73.wavesranks.logic.TierRow;
import dev.goose73.wavesranks.logic.TierTagFormat;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.group.GroupManager;
import net.luckperms.api.node.types.InheritanceNode;
import net.luckperms.api.node.types.PrefixNode;
import net.luckperms.api.node.types.SuffixNode;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * LuckPerms soft-dependency: keeps one group per tier ({@code tier_s},
 * {@code tier_high_a}, ...) carrying a coloured bracket prefix/suffix, and
 * gives every listed player the group for their current tier.
 *
 * <p>All LuckPerms work (including the possibly-blocking name to UUID
 * lookups) runs on async scheduler tasks. If LuckPerms is missing or disabled
 * in config, everything else still works and one friendly line is logged.</p>
 */
public final class TierSync implements Listener {

    /** Group name prefix, so tier groups are easy to spot and clean up. */
    public static final String GROUP_PREFIX = "tier_";

    private final WavesRanksPlugin plugin;
    private final SyncedPlayers synced;

    private boolean active;
    /** Signature (mode|priority|template) of the last successful group ensure, null = never/unknown. */
    private volatile String ensuredSignature;

    public TierSync(WavesRanksPlugin plugin, SyncedPlayers synced) {
        this.plugin = plugin;
        this.synced = synced;
    }

    /** Called on enable: decides whether syncing is possible, then syncs everyone. */
    public void start() {
        if (!plugin.configManager().luckPermsEnabled()) {
            plugin.getLogger().info("LuckPerms tier sync is disabled in config.yml - tier tags are skipped.");
            return;
        }
        if (Bukkit.getPluginManager().getPlugin("LuckPerms") == null) {
            plugin.getLogger().info("LuckPerms is not installed - tier tags are skipped.");
            return;
        }
        active = true;
        plugin.getLogger().info("LuckPerms tier sync enabled ("
                + plugin.configManager().luckPermsMode() + " tags).");
        syncAll();
    }

    /** True when tier syncing is running. */
    public boolean active() {
        return active;
    }

    /**
     * Ensures every tier group exists with our tag, syncs everyone on the
     * tierlist and clears tier groups from players no longer listed. Async.
     * Always re-ensures the groups (and forgets the marker first), so enable
     * and /ranks reload stay authoritative.
     */
    public void syncAll() {
        if (!active) {
            return;
        }
        Settings settings = settings(); // read config on the main thread
        Snapshot snapshot = snapshot();
        ensuredSignature = null;
        runSync(true, settings, snapshot, () -> {
            synced.replaceWith(snapshot.listed());
            plugin.getLogger().info("LuckPerms tier sync done: "
                    + snapshot.listed().size() + " player(s).");
        }, "sync everyone");
    }

    /** Syncs one player's tier group (add on set, clear on remove). Async. */
    public void syncPlayer(String name) {
        if (!active) {
            return;
        }
        Settings settings = settings();
        Snapshot snapshot = snapshotFor(name);
        boolean shouldHaveGroup = !snapshot.listed().isEmpty();
        // Only re-ensures the 13 groups when the settings changed since last time.
        runSync(false, settings, snapshot, () -> {
            if (shouldHaveGroup) {
                synced.add(name);
            } else {
                synced.remove(name);
            }
        }, "sync player " + name);
    }

    /**
     * Shared async sync flow: optionally ensure the groups (skipped for
     * single-player syncs when the settings signature is unchanged), then
     * apply the snapshot to the users. The marker is only set after a
     * successful ensure, so a failed run retries next time.
     */
    private void runSync(boolean forceEnsure, Settings settings, Snapshot snapshot,
                         Runnable onSuccess, String what) {
        String signature = signatureOf(settings);
        runAsync(() -> {
            try {
                LuckPerms lp = LuckPermsProvider.get();
                CompletableFuture<Void> ready;
                if (forceEnsure || !signature.equals(ensuredSignature)) {
                    ready = ensureGroups(lp, settings).whenComplete((v, error) -> {
                        if (error == null) {
                            ensuredSignature = signature;
                        }
                    });
                } else {
                    ready = CompletableFuture.completedFuture(null);
                }
                ready.thenCompose(v -> syncUsers(lp, snapshot))
                        .whenComplete((v, error) -> {
                            if (error != null) {
                                warn(what, error);
                                return;
                            }
                            onSuccess.run();
                        });
            } catch (Throwable t) {
                warn(what, t);
            }
        });
    }

    private static String signatureOf(Settings settings) {
        return settings.prefixMode() + "|" + settings.priority() + "|" + settings.template();
    }

    /** A player rejoined: their tier may have changed in tierlist.yml while offline. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!active) {
            return;
        }
        String name = event.getPlayer().getName();
        boolean onList = plugin.store().tierList().rowOf(name) != null;
        if (!onList && !synced.contains(name)) {
            return; // nothing to change for this player
        }
        syncPlayer(name);
    }

    // --------------------------------------------------------------- snapshots

    /**
     * Captures everything the async task needs: the config settings, each
     * listed player's target group (empty string = clear), and the names that
     * should end up in synced.yml.
     */
    private Snapshot snapshot() {
        TierList list = plugin.store().tierList();
        Map<String, String> groups = new LinkedHashMap<>();
        List<String> listed = new ArrayList<>();
        for (TierRow row : list.rows()) {
            for (String player : row.players()) {
                if (!PlayerNames.isValid(player)) {
                    continue; // never create junk LuckPerms data for junk names
                }
                String slug = row.tier() != null ? row.tier().slug() : "";
                groups.put(player, slug);
                if (!slug.isEmpty()) {
                    listed.add(player);
                }
            }
        }
        // Anyone remembered from an earlier sync but no longer listed still needs clearing.
        for (String name : synced.names()) {
            groups.putIfAbsent(name, "");
        }
        return new Snapshot(groups, listed);
    }

    /** Single-player version of {@link #snapshot()}. */
    private Snapshot snapshotFor(String name) {
        TierRow row = plugin.store().tierList().rowOf(name);
        Map<String, String> groups = new LinkedHashMap<>();
        List<String> listed = new ArrayList<>();
        boolean valid = PlayerNames.isValid(name);
        if (row != null && valid && row.tier() != null) {
            groups.put(name, row.tier().slug());
            listed.add(name);
        } else {
            // not listed, a junk name, or in a custom tier: clear any tier group
            groups.put(name, "");
        }
        return new Snapshot(groups, listed);
    }

    /** LuckPerms settings read on the main thread before going async. */
    private Settings settings() {
        var config = plugin.configManager();
        boolean prefixMode = !"suffix".equalsIgnoreCase(config.luckPermsMode());
        String template = prefixMode ? config.luckPermsPrefixFormat() : config.luckPermsSuffixFormat();
        return new Settings(prefixMode, config.luckPermsPriority(), template);
    }

    private record Settings(boolean prefixMode, int priority, String template) {
    }

    private record Snapshot(Map<String, String> groups, List<String> listed) {
    }

    // ------------------------------------------------------------- luckperms work

    /** Makes sure all 13 tier groups exist and carry exactly our tag. */
    private CompletableFuture<Void> ensureGroups(LuckPerms lp, Settings settings) {
        GroupManager groupManager = lp.getGroupManager();
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (Tier tier : Tier.values()) {
            String groupName = GROUP_PREFIX + tier.slug();
            String text = TierTagFormat.apply(settings.template(), tier.hexColour(), tier.displayName());
            CompletableFuture<Void> future = groupManager.loadGroup(groupName)
                    .thenCompose(existing -> existing.isPresent()
                            ? CompletableFuture.completedFuture(existing.get())
                            : groupManager.createAndLoadGroup(groupName))
                    .thenCompose(group -> {
                        // Replace whatever tag the group had with ours.
                        group.data().clear(node -> settings.prefixMode()
                                ? node instanceof PrefixNode
                                : node instanceof SuffixNode);
                        if (settings.prefixMode()) {
                            group.data().add(PrefixNode.builder(text, settings.priority()).build());
                        } else {
                            group.data().add(SuffixNode.builder(text, settings.priority()).build());
                        }
                        return groupManager.saveGroup(group);
                    });
            futures.add(future);
        }
        return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]));
    }

    /** Sets each player's tier group (and removes stale tier_ groups). */
    private CompletableFuture<Void> syncUsers(LuckPerms lp, Snapshot snapshot) {
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (Map.Entry<String, String> entry : snapshot.groups().entrySet()) {
            String name = entry.getKey();
            String slug = entry.getValue();
            try {
                // May block on a name lookup for unknown names - only ever async.
                UUID uuid = Bukkit.getOfflinePlayer(name).getUniqueId();
                futures.add(lp.getUserManager().modifyUser(uuid, user -> {
                    user.data().clear(node -> node instanceof InheritanceNode inheritance
                            && inheritance.getGroupName().startsWith(GROUP_PREFIX));
                    if (!slug.isEmpty()) {
                        user.data().add(InheritanceNode.builder(GROUP_PREFIX + slug).build());
                    }
                }));
            } catch (Throwable t) {
                warn("resolve or sync " + name, t);
            }
        }
        return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]));
    }

    private void runAsync(Runnable task) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, task);
    }

    private void warn(String what, Throwable error) {
        plugin.getLogger().warning("LuckPerms tier sync failed to " + what + ": " + error.getMessage());
    }
}
