package dev.goose73.wavesranks.command;

import dev.goose73.wavesranks.WavesRanksPlugin;
import dev.goose73.wavesranks.logic.PlayerNames;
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

/** /ranks command (alias /tierlist): view, chat, set, remove, reload. */
public final class RanksCommand implements CommandExecutor, TabCompleter {

    private static final String PERM_VIEW = "wavesranks.view";
    private static final String PERM_ADMIN = "wavesranks.admin";
    private static final String USAGE =
            "<gray>Usage: /ranks [chat|set <player> <tier>|remove <player>|reload]";

    private final WavesRanksPlugin plugin;

    public RanksCommand(WavesRanksPlugin plugin) {
        this.plugin = plugin;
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
            default -> sender.sendMessage(MiniMessage.miniMessage().deserialize(USAGE));
        }
        return true;
    }

    // ------------------------------------------------------------- subcommands

    private void setPlayer(CommandSender sender, String[] args) {
        var config = plugin.configManager();
        if (!sender.hasPermission(PERM_ADMIN)) {
            config.send(sender, "no-permission");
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
        if (!sender.hasPermission(PERM_ADMIN)) {
            config.send(sender, "no-permission");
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
        if (!sender.hasPermission(PERM_ADMIN)) {
            config.send(sender, "no-permission");
            return;
        }
        plugin.reloadEverything();
        config.send(sender, "reloaded");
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
        boolean admin = sender.hasPermission(PERM_ADMIN);
        if (args.length == 1) {
            List<String> options = new ArrayList<>();
            if (sender.hasPermission(PERM_VIEW)) {
                options.add("chat");
            }
            if (admin) {
                options.add("set");
                options.add("remove");
                options.add("reload");
            }
            return filter(options, args[0]);
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        if (!admin) {
            return List.of();
        }
        if (args.length == 2 && sub.equals("set")) {
            return filter(onlineNames(), args[1]);
        }
        if (args.length == 3 && sub.equals("set")) {
            return filter(TierNames.slugs(), args[2]);
        }
        if (args.length == 2 && sub.equals("remove")) {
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
        return List.of();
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
