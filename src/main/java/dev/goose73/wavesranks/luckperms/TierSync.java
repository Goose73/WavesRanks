package dev.goose73.wavesranks.luckperms;

import dev.goose73.wavesranks.WavesRanksPlugin;
import dev.goose73.wavesranks.logic.PlayerNames;
import dev.goose73.wavesranks.logic.StaffTag;
import dev.goose73.wavesranks.logic.StaffTagAssignments;
import dev.goose73.wavesranks.logic.StaffTagConfig;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * LuckPerms soft-dependency: keeps one group per tier ({@code tier_s},
 * {@code tier_high_a}, ...) carrying a coloured bracket prefix/suffix, and
 * gives every listed player the group for their current tier. When staff tags
 * are enabled it also keeps one group per staff tag ({@code owner},
 * {@code admin}, ...) at a higher priority, so OWNER/ADMIN/STAFF/TIER TESTER
 * win the chat prefix while the player keeps their competitive tier group.
 *
 * <p>The plugin only ever touches the groups it manages: tier groups for
 * everyone in the snapshot, and staff groups for players who have a staff tag
 * or were given one by an earlier sync. Everything else is left alone so the
 * server owner can manage groups by hand with {@code /lp}.</p>
 *
 * <p>All LuckPerms work (including the possibly-blocking name to UUID
 * lookups) runs on async scheduler tasks. If LuckPerms is missing or disabled
 * in config, everything else still works and one friendly line is logged.</p>
 */
public final class TierSync implements Listener {

    /** Group name prefix, so tier groups are easy to spot and clean up. */
    public static final String GROUP_PREFIX = "tier_";

    /**
     * The exact tier-owned group names: {@code tier_<slug>} for every
     * {@link Tier} (tier_s ... tier_sub_f), lowercase. Only these are ours to
     * clear and to reserve - other names starting with {@code tier_} (such as
     * the default staff group {@code tier_tester}) are not tier groups.
     */
    private static final Set<String> TIER_GROUPS = buildTierGroups();

    private static Set<String> buildTierGroups() {
        Set<String> groups = new HashSet<>();
        for (Tier tier : Tier.values()) {
            groups.add(GROUP_PREFIX + tier.slug());
        }
        return Set.copyOf(groups);
    }

    private final WavesRanksPlugin plugin;
    private final SyncedPlayers synced;
    /** Players we have given (or previously given) a staff tag group. */
    private final SyncedPlayers staffSynced;

    private boolean active;
    /** Signature (mode|priority|template|staff...) of the last successful group ensure, null = never/unknown. */
    private volatile String ensuredSignature;

    public TierSync(WavesRanksPlugin plugin, SyncedPlayers synced) {
        this.plugin = plugin;
        this.synced = synced;
        this.staffSynced = new SyncedPlayers(plugin, "staff-synced.yml");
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
        try {
            staffSynced.load();
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not load staff-synced.yml: " + t.getMessage());
        }
        active = true;
        plugin.getLogger().info("LuckPerms tier sync enabled ("
                + plugin.configManager().luckPermsMode() + " tags).");
        if (plugin.configManager().staffTagsEnabled()) {
            plugin.getLogger().info("LuckPerms staff tag sync enabled (" + staffTagIds() + ").");
        }
        syncAll();
    }

    /** Ids of the configured staff tags, e.g. {@code owner, admin, staff, tier_tester}. */
    private String staffTagIds() {
        StringBuilder ids = new StringBuilder();
        for (StaffTagConfig cfg : plugin.configManager().staffTagConfigs()) {
            if (ids.length() > 0) {
                ids.append(", ");
            }
            ids.append(cfg.tag().id());
        }
        return ids.toString();
    }

    /** True when tier syncing is running. */
    public boolean active() {
        return active;
    }

    /**
     * Ensures every tier group (and staff tag group) exists with our tag,
     * syncs everyone on the tierlist and clears tier groups from players no
     * longer listed. Async. Always re-ensures the groups (and forgets the
     * marker first), so enable and /ranks reload stay authoritative.
     */
    public void syncAll() {
        if (!active) {
            return;
        }
        Settings settings = settings(); // read config on the main thread
        Snapshot snapshot = snapshot(settings);
        ensuredSignature = null;
        runSync(true, settings, snapshot, () -> {
            synced.replaceWith(snapshot.listed());
            plugin.getLogger().info("LuckPerms tier sync done: "
                    + snapshot.listed().size() + " player(s).");
            if (settings.staffEnabled()) {
                staffSynced.replaceWith(snapshot.staffAssigned());
                plugin.getLogger().info("LuckPerms staff tag sync: "
                        + snapshot.staffAssigned().size() + " player(s) with staff tags.");
            }
        }, "sync everyone");
    }

    /** Syncs one player's tier group (add on set, clear on remove). Async. */
    public void syncPlayer(String name) {
        if (!active) {
            return;
        }
        Settings settings = settings();
        Snapshot snapshot = snapshotFor(name, settings);
        boolean shouldHaveGroup = !snapshot.listed().isEmpty();
        boolean staffManaged = snapshot.staff().containsKey(name);
        boolean staffAssigned = snapshot.staffAssigned().contains(name);
        // Only re-ensures the groups when the settings signature changed since last time.
        runSync(false, settings, snapshot, () -> {
            if (shouldHaveGroup) {
                synced.add(name);
            } else {
                synced.remove(name);
            }
            if (staffManaged) {
                if (staffAssigned) {
                    staffSynced.add(name);
                } else {
                    staffSynced.remove(name);
                }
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
                ready.thenCompose(v -> syncUsers(lp, settings, snapshot))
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

    /** Cache key covering everything that changes what the groups should look like. */
    private static String signatureOf(Settings settings) {
        StringBuilder sb = new StringBuilder();
        sb.append(settings.prefixMode()).append('|')
                .append(settings.priority()).append('|')
                .append(settings.template()).append('|')
                .append(settings.staffEnabled()).append('|')
                .append(settings.tierSuffixEnabled()).append('|')
                .append(settings.tierSuffixPriority()).append('|')
                .append(settings.suffixTemplate());
        for (StaffTagConfig cfg : settings.staffConfigs()) {
            sb.append('|').append(cfg.tag().id()).append(':').append(cfg.label())
                    .append(':').append(cfg.hex()).append(':').append(cfg.priority())
                    .append(':').append(cfg.group());
        }
        return sb.toString();
    }

    /** A player rejoined: their tier may have changed in tierlist.yml while offline. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!active) {
            return;
        }
        String name = event.getPlayer().getName();
        boolean onList = plugin.store().tierList().rowOf(name) != null;
        boolean staffAssigned = !plugin.staffTags().assignments().tagsOf(name).isEmpty();
        if (!onList && !synced.contains(name) && !staffAssigned && !staffSynced.contains(name)) {
            return; // nothing to change for this player
        }
        syncPlayer(name);
    }

    // --------------------------------------------------------------- snapshots

    /**
     * Captures everything the async task needs: the config settings, each
     * listed player's target tier group (empty string = clear), the names
     * that should end up in synced.yml, and - when staff tags are enabled -
     * which players are staff-managed with which staff groups.
     */
    private Snapshot snapshot(Settings settings) {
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

        Map<String, List<String>> staff = new LinkedHashMap<>();
        List<String> staffAssigned = new ArrayList<>();
        if (settings.staffEnabled()) {
            Map<StaffTag, StaffTagConfig> byTag = new HashMap<>();
            for (StaffTagConfig cfg : settings.staffConfigs()) {
                byTag.put(cfg.tag(), cfg);
            }
            StaffTagAssignments assignments = plugin.staffTags().assignments();
            for (String name : assignments.allPlayers()) {
                if (!PlayerNames.isValid(name)) {
                    continue;
                }
                List<String> staffGroups = new ArrayList<>();
                for (StaffTag tag : assignments.tagsOf(name)) {
                    StaffTagConfig cfg = byTag.get(tag);
                    if (cfg != null) { // tags missing from the current settings are ignored
                        addValidGroup(staffGroups, cfg);
                    }
                }
                staff.put(name, staffGroups);
                staffAssigned.add(name);
            }
            // Remembered staff players whose assignments were removed still need cleaning up.
            for (String name : staffSynced.names()) {
                staff.putIfAbsent(name, List.of());
            }
        }
        return new Snapshot(groups, listed, staff, staffAssigned);
    }

    /** Single-player version of {@link #snapshot(Settings)}. */
    private Snapshot snapshotFor(String name, Settings settings) {
        TierList list = plugin.store().tierList();
        TierRow row = list.rowOf(name);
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

        Map<String, List<String>> staff = new LinkedHashMap<>();
        List<String> staffAssigned = new ArrayList<>();
        if (settings.staffEnabled() && valid) {
            StaffTagAssignments assignments = plugin.staffTags().assignments();
            Set<StaffTag> tags = assignments.tagsOf(name);
            // Managed when they hold a tag or were staff-synced before (for cleanup).
            if (!tags.isEmpty() || staffSynced.contains(name)) {
                List<String> staffGroups = new ArrayList<>();
                if (!tags.isEmpty()) {
                    for (StaffTagConfig cfg : settings.staffConfigs()) {
                        if (tags.contains(cfg.tag())) {
                            addValidGroup(staffGroups, cfg);
                        }
                    }
                    staffAssigned.add(name);
                }
                staff.put(name, staffGroups);
            }
        }
        return new Snapshot(groups, listed, staff, staffAssigned);
    }

    /** LuckPerms settings read on the main thread before going async. */
    private Settings settings() {
        var config = plugin.configManager();
        boolean prefixMode = !"suffix".equalsIgnoreCase(config.luckPermsMode());
        String template = prefixMode ? config.luckPermsPrefixFormat() : config.luckPermsSuffixFormat();
        return new Settings(prefixMode, config.luckPermsPriority(), template,
                config.staffTagsEnabled(), config.staffTagConfigs(),
                config.staffTierSuffixEnabled(), config.staffTierSuffixPriority(),
                config.luckPermsSuffixFormat());
    }

    /**
     * @param suffixTemplate always the configured {@code suffix-format}, used
     *                       for the per-player staff tier suffix regardless of mode
     */
    private record Settings(boolean prefixMode, int priority, String template,
                            boolean staffEnabled, List<StaffTagConfig> staffConfigs,
                            boolean tierSuffixEnabled, int tierSuffixPriority,
                            String suffixTemplate) {
    }

    /**
     * {@code groups} = tier snapshot (present = tier part applies, slug empty =
     * clear); {@code staff} = staff snapshot (present = staff part applies,
     * empty list = remove all managed staff groups); {@code staffAssigned} =
     * valid-named players holding at least one assigned staff tag.
     */
    private record Snapshot(Map<String, String> groups, List<String> listed,
                           Map<String, List<String>> staff, List<String> staffAssigned) {
    }

    // ------------------------------------------------------------- luckperms work

    /** Makes sure all 12 tier groups (and the staff tag groups) exist and carry exactly our tag. */
    private CompletableFuture<Void> ensureGroups(LuckPerms lp, Settings settings) {
        GroupManager groupManager = lp.getGroupManager();
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (Tier tier : Tier.values()) {
            String groupName = GROUP_PREFIX + tier.slug();
            String text = TierTagFormat.apply(settings.template(), tier.hexColour(), tier.displayName());
            futures.add(ensureGroupTag(groupManager, settings, groupName, text, settings.priority()));
        }
        if (settings.staffEnabled()) {
            Set<String> seenGroups = new HashSet<>();
            for (StaffTagConfig cfg : settings.staffConfigs()) {
                String group = cfg.group() == null ? "" : cfg.group().trim().toLowerCase(Locale.ROOT);
                String problem = null;
                if (group.isEmpty()) {
                    problem = "the group name is blank";
                } else if (TIER_GROUPS.contains(group)) {
                    problem = "'" + group + "' is one of the competitive tier groups and cannot be used for a staff tag";
                } else if (!seenGroups.add(group)) {
                    problem = "another staff tag already uses the group '" + group + "'";
                }
                if (problem != null) {
                    plugin.getLogger().warning("Staff tag '" + cfg.tag().id() + "' not synced: " + problem + ".");
                    continue;
                }
                String text = TierTagFormat.apply(settings.template(), cfg.hex(), cfg.label());
                futures.add(ensureGroupTag(groupManager, settings, group, text, cfg.priority()));
            }
        }
        return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]));
    }

    /** Loads (or creates) one group, replaces its prefix/suffix tag with ours and saves it. */
    private CompletableFuture<Void> ensureGroupTag(GroupManager groupManager, Settings settings,
                                                   String groupName, String text, int priority) {
        return groupManager.loadGroup(groupName)
                .thenCompose(existing -> existing.isPresent()
                        ? CompletableFuture.completedFuture(existing.get())
                        : groupManager.createAndLoadGroup(groupName))
                .thenCompose(group -> {
                    // Replace whatever tag the group had with ours.
                    group.data().clear(node -> settings.prefixMode()
                            ? node instanceof PrefixNode
                            : node instanceof SuffixNode);
                    if (settings.prefixMode()) {
                        group.data().add(PrefixNode.builder(text, priority).build());
                    } else {
                        group.data().add(SuffixNode.builder(text, priority).build());
                    }
                    return groupManager.saveGroup(group);
                });
    }

    /**
     * Sets each player's tier group (and removes stale tier_ groups), and for
     * staff-managed players adds/removes the configured staff groups. Players
     * outside both snapshots are never touched.
     */
    private CompletableFuture<Void> syncUsers(LuckPerms lp, Settings settings, Snapshot snapshot) {
        Set<String> staffGroups = validStaffGroups(settings);
        // The 12 possible tier suffix texts, computed once for this sync run.
        Set<String> tierSuffixTexts = buildTierSuffixTexts(settings.suffixTemplate());
        Set<String> names = new LinkedHashSet<>(snapshot.groups().keySet());
        names.addAll(snapshot.staff().keySet());

        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (String name : names) {
            String slug = snapshot.groups().get(name);       // null = leave tier groups alone
            List<String> staffForPlayer = snapshot.staff().get(name); // null = leave staff groups alone
            try {
                // May block on a name lookup for unknown names - only ever async.
                UUID uuid = Bukkit.getOfflinePlayer(name).getUniqueId();
                futures.add(lp.getUserManager().modifyUser(uuid, user -> {
                    if (slug != null) {
                        // Stale tier_* groups (old tier_high_e, ...) go, but a
                        // staff group that merely starts with "tier_" (the
                        // default tier_tester) survives the tier part - the
                        // staff part below owns it.
                        user.data().clear(node -> node instanceof InheritanceNode inheritance
                                && inheritance.getGroupName().startsWith(GROUP_PREFIX)
                                && !staffGroups.contains(inheritance.getGroupName().toLowerCase(Locale.ROOT)));
                        if (!slug.isEmpty()) {
                            user.data().add(InheritanceNode.builder(GROUP_PREFIX + slug).build());
                        }
                    }
                    if (staffForPlayer != null) {
                        user.data().clear(node -> node instanceof InheritanceNode inheritance
                                && staffGroups.contains(inheritance.getGroupName().toLowerCase(Locale.ROOT)));
                        for (String staffGroup : staffForPlayer) {
                            user.data().add(InheritanceNode.builder(staffGroup).build());
                        }
                        // Staffed players keep the staff tag as the prefix and
                        // show their competitive tier after the name instead.
                        // Only our own nodes (our priority + one of the 12 texts)
                        // are cleared, so suffixes set by hand are left alone.
                        user.data().clear(node -> node instanceof SuffixNode s
                                && s.getPriority() == settings.tierSuffixPriority()
                                && tierSuffixTexts.contains(s.getMetaValue()));
                        // No suffix when the tag list is empty (cleanup pass),
                        // the feature/mode says no, or the player has no real tier.
                        if (!staffForPlayer.isEmpty()
                                && settings.tierSuffixEnabled()
                                && settings.prefixMode()
                                && slug != null && !slug.isEmpty()) {
                            Tier.parse(slug).ifPresent(tier -> user.data().add(SuffixNode.builder(
                                    TierTagFormat.apply(settings.suffixTemplate(),
                                            tier.hexColour(), tier.displayName()),
                                    settings.tierSuffixPriority()).build()));
                        }
                    }
                }));
            } catch (Throwable t) {
                warn("resolve or sync " + name, t);
            }
        }
        return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]));
    }

    /**
     * The 12 possible per-player tier suffix texts (one per {@link Tier}) for
     * the configured suffix template - e.g. {@code " &r&#f2a0a0[Low F]"} with
     * the default {@code suffix-format} {@code " &r&#{hex}[{tier}]} and Low F
     * ({@code #f2a0a0}).
     */
    private static Set<String> buildTierSuffixTexts(String suffixTemplate) {
        Set<String> texts = new HashSet<>();
        for (Tier tier : Tier.values()) {
            texts.add(TierTagFormat.apply(suffixTemplate, tier.hexColour(), tier.displayName()));
        }
        return Set.copyOf(texts);
    }

    // ------------------------------------------------------------- staff helpers

    /** The configured staff group names the plugin is allowed to add/remove (invalid ones dropped). */
    private static Set<String> validStaffGroups(Settings settings) {
        Set<String> out = new HashSet<>();
        for (StaffTagConfig cfg : settings.staffConfigs()) {
            String group = validGroup(cfg);
            if (group != null) {
                out.add(group);
            }
        }
        return out;
    }

    /** The configured group normalised for LuckPerms, or null when it is unusable. */
    private static String validGroup(StaffTagConfig cfg) {
        String group = cfg.group() == null ? "" : cfg.group().trim().toLowerCase(Locale.ROOT);
        // Only the 12 real tier groups are off limits; tier_tester is a staff group.
        return group.isEmpty() || TIER_GROUPS.contains(group) ? null : group;
    }

    /** Appends the cfg's valid group to {@code out} unless it is already there. */
    private static void addValidGroup(List<String> out, StaffTagConfig cfg) {
        String group = validGroup(cfg);
        if (group != null && !out.contains(group)) {
            out.add(group);
        }
    }

    // ------------------------------------------------------------------ plumbing

    private void runAsync(Runnable task) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, task);
    }

    private void warn(String what, Throwable error) {
        plugin.getLogger().warning("LuckPerms tier sync failed to " + what + ": " + error.getMessage());
    }
}
