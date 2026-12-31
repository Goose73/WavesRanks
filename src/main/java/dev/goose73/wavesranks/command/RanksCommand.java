package dev.goose73.wavesranks.command;

import dev.goose73.wavesranks.WavesRanksPlugin;
import dev.goose73.wavesranks.logic.PlayerNames;
import dev.goose73.wavesranks.logic.StaffTag;
import dev.goose73.wavesranks.logic.StaffTagConfig;
import dev.goose73.wavesranks.logic.Tier;
import dev.goose73.wavesranks.logic.TierList;
import dev.goose73.wavesranks.logic.TierNames;
import dev.goose73.wavesranks.logic.TierRow;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** /ranks command (alias /tierlist): view, chat, set, remove, reload, staff tags. */
public final class RanksCommand implements CommandExecutor, TabCompleter {

    private static final String PERM_VIEW = "wavesranks.view";
    private static final String USAGE =
            "<gray>Usage: /ranks [chat|set <player> <tier>|remove <player>|reload|tag <set|remove|list> <player> [tag]]";

    private final WavesRanksPlugin plugin;

    public RanksCommand(WavesRanksPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Administrative commands are server-operator only: console and opped
     * players are allowed, everyone else is denied - even if another plugin
     * grants them permission nodes.
     */
    private static boolean canAdmin(CommandSender sender) {
        return !(sender instanceof Player player) || player.isOp();
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage(MiniMessage.miniMessage().deserialize(USAGE));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!sender.hasPermission(PERM_VIEW)) {
                plugin.configManager().send(sender, "no-permission");
                return true;
            }
            if (sender instanceof Player player) {
                plugin.gui().open(player, 1);
            } else {
                showChat(sender);
            }
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "chat" -> {
                if (!sender.hasPermission(PERM_VIEW)) {
                    plugin.configManager().send(sender, "no-permission");
                    return true;
                }
                showChat(sender);
            }
            case "set" -> setPlayer(sender, args);
            case "remove" -> removePlayer(sender, args);
            case "reload" -> reload(sender);
            case "tag" -> tagCommand(sender, args);
            default -> sendUsage(sender);
        }
        return true;
    }

    // ------------------------------------------------------------- subcommands

    private void setPlayer(CommandSender sender, String[] args) {
        var config = plugin.configManager();
        if (!canAdmin(sender)) {
            config.send(sender, "admin-only");
            return;
        }

        String playerName = args.length >= 2 ? args[1] : "";
        if (!PlayerNames.isValid(playerName)) {
            config.send(sender, "invalid-player", "input", playerName);
            return;
        }
        String tierInput = args.length >= 3 ? args[2] : "";
        Tier tier = Tier.parse(tierInput).orElse(null);
        if (tier == null) {
            config.send(sender, "unknown-tier", "input", tierInput, "tiers", TierNames.slugsString());
            return;
        }

        TierList list = plugin.store().tierList();
        if (!list.canSet(playerName, tier, config.sTierMax())) {
            config.send(sender, "set-s-tier-full",
                    "player", playerName,
                    "max", String.valueOf(config.sTierMax()));
            return;
        }

        String previous = list.set(playerName, tier);
        plugin.store().save();

        TierRow target = list.row(tier);
        if (previous != null && !previous.equalsIgnoreCase(tier.displayName())) {
            String oldHex = Tier.parse(previous).map(Tier::hexColour).orElse(TierRow.FALLBACK_HEX);
            config.send(sender, "set-moved",
                    "player", playerName,
                    "old_tier", TierNames.snippet(oldHex, previous),
                    "tier", target.snippet());
        } else {
            config.send(sender, "set-success", "player", playerName, "tier", target.snippet());
        }

        plugin.heads().ensure(playerName);
        plugin.gui().refreshOpen();
        plugin.tierSync().syncPlayer(playerName);
    }

    private void removePlayer(CommandSender sender, String[] args) {
        var config = plugin.configManager();
        if (!canAdmin(sender)) {
            config.send(sender, "admin-only");
            return;
        }

        String playerName = args.length >= 2 ? args[1] : "";
        TierList list = plugin.store().tierList();
        String removedFrom = list.remove(playerName);
        if (removedFrom == null) {
            config.send(sender, "not-on-list", "player", playerName);
            return;
        }
        plugin.store().save();

        String hex = Tier.parse(removedFrom).map(Tier::hexColour).orElse(TierRow.FALLBACK_HEX);
        config.send(sender, "removed",
                "player", playerName,
                "tier", TierNames.snippet(hex, removedFrom));
        plugin.gui().refreshOpen();
        plugin.tierSync().syncPlayer(playerName);
    }

    private void reload(CommandSender sender) {
        var config = plugin.configManager();
        if (!canAdmin(sender)) {
            config.send(sender, "admin-only");
            return;
        }
        plugin.reloadEverything();
        config.send(sender, "reloaded");
    }

    // --------------------------------------------------------------- staff tags

    /**
     * {@code /ranks tag set|remove|list ...} - operator-only management of the
     * staff tags (owner/admin/staff/tier_tester), stored separately from the
     * competitive tier list.
     */
    private void tagCommand(CommandSender sender, String[] args) {
        var config = plugin.configManager();
        if (!canAdmin(sender)) {
            config.send(sender, "admin-only");
            return;
        }
        String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "";
        switch (action) {
            case "set" -> tagSet(sender, args);
            case "remove" -> tagRemove(sender, args);
            case "list" -> tagList(sender, args);
            default -> sendUsage(sender);
        }
    }

    private void tagSet(CommandSender sender, String[] args) {
        var config = plugin.configManager();
        if (args.length != 4) {
            sendUsage(sender);
            return;
        }
        if (!config.staffTagsEnabled()) {
            config.send(sender, "tag-disabled");
            return;
        }
        String playerName = args[2];
        if (!PlayerNames.isValid(playerName)) {
            config.send(sender, "invalid-player", "input", playerName);
            return;
        }
        StaffTag staffTag = StaffTag.parse(args[3]).orElse(null);
        if (staffTag == null) {
            config.send(sender, "unknown-tag", "input", args[3], "tags", StaffTag.idsString());
            return;
        }

        String snippet = staffTagSnippet(staffTag);
        boolean added = plugin.staffTags().assignments().add(playerName, staffTag);
        if (added) {
            plugin.staffTags().save();
            plugin.tierSync().syncPlayer(playerName);
            config.send(sender, "tag-set-success", "player", playerName, "tag", snippet);
        } else {
            config.send(sender, "tag-already-set", "player", playerName, "tag", snippet);
        }
    }

    private void tagRemove(CommandSender sender, String[] args) {
        var config = plugin.configManager();
        if (args.length != 4) {
            sendUsage(sender);
            return;
        }
        if (!config.staffTagsEnabled()) {
            config.send(sender, "tag-disabled");
            return;
        }
        String playerName = args[2];
        if (!PlayerNames.isValid(playerName)) {
            config.send(sender, "invalid-player", "input", playerName);
            return;
        }
        StaffTag staffTag = StaffTag.parse(args[3]).orElse(null);
        if (staffTag == null) {
            config.send(sender, "unknown-tag", "input", args[3], "tags", StaffTag.idsString());
            return;
        }

        String snippet = staffTagSnippet(staffTag);
        boolean removed = plugin.staffTags().assignments().remove(playerName, staffTag);
        if (removed) {
            plugin.staffTags().save();
            plugin.tierSync().syncPlayer(playerName);
            config.send(sender, "tag-removed", "player", playerName, "tag", snippet);
        } else {
            config.send(sender, "tag-not-set", "player", playerName, "tag", snippet);
        }
    }

    private void tagList(CommandSender sender, String[] args) {
        var config = plugin.configManager();
        if (args.length != 3) {
            sendUsage(sender);
            return;
        }
        // Note: listing reads stored assignments only, so it works even when
        // staff tags are disabled in config.yml (set/remove do not).
        String playerName = args[2];
        if (!PlayerNames.isValid(playerName)) {
            config.send(sender, "invalid-player", "input", playerName);
            return;
        }

        config.send(sender, "tag-list-header", "player", playerName);
        var assignments = plugin.staffTags().assignments();
        boolean any = false;
        for (StaffTag staffTag : assignments.tagsOf(playerName)) {
            any = true;
            config.send(sender, "tag-list-entry", "tag", staffTagSnippet(staffTag));
        }
        if (!any) {
            config.send(sender, "tag-list-empty", "player", playerName);
        }

        TierRow row = plugin.store().tierList().rowOf(playerName);
        if (row != null) {
            config.send(sender, "tag-list-tier", "tier", row.snippet());
        } else {
            config.send(sender, "tag-list-tier-none");
        }
    }

    /** MiniMessage snippet of a staff tag's coloured bold label, from config if customised. */
    private String staffTagSnippet(StaffTag staffTag) {
        StaffTagConfig cfg = null;
        for (StaffTagConfig candidate : plugin.configManager().staffTagConfigs()) {
            if (candidate.tag() == staffTag) {
                cfg = candidate;
                break;
            }
        }
        if (cfg != null) {
            return TierNames.snippet(cfg.hex(), cfg.label());
        }
        return TierNames.snippet(staffTag.defaultHex(), staffTag.label());
    }

    // --------------------------------------------------------------- chat view

    /** Prints the tier list in chat: header, one line per tier, footer. */
    private void showChat(CommandSender sender) {
        var config = plugin.configManager();
        var list = plugin.store().tierList();
        MiniMessage mm = MiniMessage.miniMessage();

        String header = config.template("list-header");
        if (!header.isBlank()) {
            sender.sendMessage(mm.deserialize(header));
        }

        for (TierRow row : list.rows()) {
            StringBuilder line = new StringBuilder();
            line.append('<').append(row.hexColour()).append("><bold>")
                    .append(TierNames.escape(row.name())).append("</bold> <dark_gray>» <reset>");
            List<String> players = row.players();
            if (players.isEmpty()) {
                line.append(config.template("no-players"));
            } else {
                for (int i = 0; i < players.size(); i++) {
                    if (i > 0) {
                        line.append("<gray>, ");
                    }
                    line.append("<white>").append(TierNames.escape(players.get(i)));
                }
            }
            sender.sendMessage(mm.deserialize(line.toString()));
        }

        String footer = config.template("list-footer");
        if (!footer.isBlank()) {
            sender.sendMessage(mm.deserialize(footer));
        }
    }

    // ----------------------------------------------------------- tab completion

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean admin = canAdmin(sender);
        if (args.length == 1) {
            List<String> options = new ArrayList<>();
            if (sender.hasPermission(PERM_VIEW)) {
                options.add("chat");
            }
            if (admin) {
                options.add("set");
                options.add("remove");
                options.add("reload");
                options.add("tag");
            }
            return filter(options, args[0]);
        }
        if (!admin) {
            return List.of(); // viewing only beyond the first argument
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            if (sub.equals("set")) {
                return filter(onlineNames(), args[1]);
            }
            if (sub.equals("remove")) {
                // tierlist players first, then online players, deduped case-insensitively
                Map<String, String> names = new LinkedHashMap<>();
                for (String name : plugin.store().tierList().allPlayers()) {
                    names.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
                }
                for (String name : onlineNames()) {
                    names.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
                }
                return filter(new ArrayList<>(names.values()), args[1]);
            }
            if (sub.equals("tag")) {
                return filter(List.of("set", "remove", "list"), args[1]);
            }
            return List.of();
        }
        if (args.length == 3) {
            if (sub.equals("set")) {
                return filter(TierNames.slugs(), args[2]);
            }
            if (sub.equals("tag")) {
                String action = args[1].toLowerCase(Locale.ROOT);
                if (action.equals("set") || action.equals("remove") || action.equals("list")) {
                    return filter(tagCandidatePlayers(), args[2]);
                }
                return List.of();
            }
            return List.of();
        }
        if (args.length == 4 && sub.equals("tag")) {
            String action = args[1].toLowerCase(Locale.ROOT);
            if (action.equals("set") || action.equals("remove")) {
                List<String> ids = new ArrayList<>();
                for (StaffTag tag : StaffTag.values()) {
                    ids.add(tag.id());
                }
                return filter(ids, args[3]);
            }
        }
        return List.of();
    }

    /** Listed tierlist players + online players + staff-tag-assigned players, deduped. */
    private List<String> tagCandidatePlayers() {
        Map<String, String> names = new LinkedHashMap<>();
        for (String name : plugin.store().tierList().allPlayers()) {
            names.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
        }
        for (String name : onlineNames()) {
            names.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
        }
        for (String name : plugin.staffTags().assignments().allPlayers()) {
            names.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
        }
        return new ArrayList<>(names.values());
    }

    private List<String> onlineNames() {
        List<String> out = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            out.add(player.getName());
        }
        return out;
    }

    private static List<String> filter(List<String> options, String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(lower)) {
                out.add(option);
            }
        }
        return out;
    }
}
