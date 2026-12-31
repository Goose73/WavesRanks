package dev.goose73.wavesranks.logic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The tier list: ordered rows of players. Every player lives in exactly one
 * row (case-insensitive). Custom tiers loaded from tierlist.yml are kept as
 * extra rows after the known tiers so the GUI and chat can still render them.
 * Pure logic - no Bukkit/Paper types.
 */
public final class TierList {

    /** Rows top to bottom: the 13 known tiers, then custom tiers in file order. */
    private final List<TierRow> rows = new ArrayList<>();
    /** lowercase player name -> the row they are in. */
    private final Map<String, TierRow> index = new HashMap<>();

    /** Creates the 13 default tiers, all empty. */
    public TierList() {
        for (Tier tier : Tier.values()) {
            rows.add(new TierRow(tier));
        }
    }

    /** Ordered rows, top to bottom (unmodifiable copy). */
    public List<TierRow> rows() {
        return List.copyOf(rows);
    }

    /** The row for a known tier (never null). */
    public TierRow row(Tier tier) {
        for (TierRow row : rows) {
            if (row.tier() == tier) {
                return row;
            }
        }
        throw new IllegalStateException("Missing tier row: " + tier);
    }

    /** The row a player is currently in, or null if they are not listed. */
    public TierRow rowOf(String player) {
        if (player == null) {
            return null;
        }
        return index.get(player.trim().toLowerCase(Locale.ROOT));
    }

    /** Display name of the player's current tier, or null if not listed. */
    public String tierOf(String player) {
        TierRow row = rowOf(player);
        return row != null ? row.name() : null;
    }

    /**
     * Adds the player to the tier, or moves them there if already listed.
     * Returns the previous tier's display name, or null if they were new.
     */
    public String set(String player, Tier tier) {
        String name = player.trim();
        String key = name.toLowerCase(Locale.ROOT);
        TierRow target = row(tier);
        TierRow current = index.get(key);
        if (current == target) {
            return target.name();
        }
        if (current != null) {
            current.removePlayerIgnoreCase(name);
            index.remove(key);
        }
        target.addPlayer(name);
        index.put(key, target);
        return current != null ? current.name() : null;
    }

    /** Removes the player from wherever they are. Returns the tier they were in, or null. */
    public String remove(String player) {
        if (player == null) {
            return null;
        }
        TierRow row = rowOf(player);
        if (row == null) {
            return null;
        }
        row.removePlayerIgnoreCase(player.trim());
        index.remove(player.trim().toLowerCase(Locale.ROOT));
        return row.name();
    }

    /** Players in a known tier, in order (unmodifiable copy). */
    public List<String> players(Tier tier) {
        return row(tier).players();
    }

    /** Every listed player name, in row order (for tab completion and syncing). */
    public List<String> allPlayers() {
        List<String> out = new ArrayList<>();
        for (TierRow row : rows) {
            out.addAll(row.players());
        }
        return out;
    }

    /**
     * Whether {@code set(player, tier)} is allowed under the S tier cap.
     * Only S is capped (and only when the max is positive); a player who is
     * already in S moving within S never counts against the cap.
     */
    public boolean canSet(String player, Tier tier, int sTierMax) {
        if (tier != Tier.S || sTierMax <= 0) {
            return true;
        }
        TierRow current = rowOf(player);
        if (current != null && current.tier() == Tier.S) {
            return true;
        }
        return row(Tier.S).size() < sTierMax;
    }

    /** True when the S tier is at its cap (max &lt;= 0 means unlimited). */
    public boolean isFull(Tier tier, int sTierMax) {
        return tier == Tier.S && sTierMax > 0 && row(Tier.S).size() >= sTierMax;
    }

    /** Row display name to player names, in row order, for saving to YAML. */
    public LinkedHashMap<String, List<String>> toSectionMap() {
        LinkedHashMap<String, List<String>> map = new LinkedHashMap<>();
        for (TierRow row : rows) {
            // Fresh list per row: List.copyOf() shares a single instance for
            // every empty row, and SnakeYAML would save repeated instances as
            // YAML anchors/aliases (&id001 / *id001).
            map.put(row.name(), new ArrayList<>(row.players()));
        }
        return map;
    }

    /**
     * True when this row name was a real tier in v1.0.0 but was removed in
     * v1.1.0 (the old High E / Low E tiers). Old tierlist.yml files that still
     * mention them load those names as custom rows so the players aren't lost.
     */
    public static boolean isRemovedLegacyTierName(String name) {
        if (name == null) {
            return false;
        }
        String key = name.trim().toLowerCase(Locale.ROOT)
                .replace(" ", "")
                .replace("_", "")
                .replace("-", "");
        return key.equals("highe") || key.equals("lowe");
    }

    /** Custom rows that came from the removed v1.0.0 E tiers (players may need moving). */
    public List<TierRow> removedLegacyRows() {
        List<TierRow> out = new ArrayList<>();
        for (TierRow row : rows) {
            if (row.tier() == null && isRemovedLegacyTierName(row.name())) {
                out.add(row);
            }
        }
        return out;
    }

    /**
     * Drops custom rows that used to be the old E tiers once they have no
     * players left (so they disappear after everyone in them has been moved or
     * removed). Returns how many rows were dropped. Safe to call before saving.
     */
    public int removeEmptyLegacyRows() {
        int before = rows.size();
        rows.removeIf(row -> row.tier() == null && row.size() == 0 && isRemovedLegacyTierName(row.name()));
        return before - rows.size();
    }

    /** Result of loading a YAML tiers section: the rebuilt list plus warnings. */
    public record LoadResult(TierList list, List<String> warnings) {
    }

    /**
     * Rebuilds a tier list from a YAML {@code tiers:} section. Rules:
     * <ul>
     *   <li>known tiers always come back in canonical order, missing ones
     *       re-added empty; unknown keys are kept as extra rows appended at
     *       the end in file order;</li>
     *   <li>tier keys are matched case-insensitively to the defaults
     *       (e.g. {@code high a} or {@code high_a} to {@code High A});</li>
     *   <li>values that are not lists, and non-string/blank entries, are
     *       ignored with a warning;</li>
     *   <li>duplicate player names (across all tiers, case-insensitive) are
     *       deduped to the first occurrence.</li>
     * </ul>
     */
    public static LoadResult fromSectionMap(Map<?, ?> section) {
        TierList list = new TierList();
        List<String> warnings = new ArrayList<>();
        if (section == null || section.isEmpty()) {
            return new LoadResult(list, warnings);
        }

        Map<String, TierRow> extraRows = new LinkedHashMap<>(); // lowercase name -> row (file order)
        Map<String, String> seen = new HashMap<>();             // lowercase player -> tier they are in

        for (Map.Entry<?, ?> entry : section.entrySet()) {
            if (!(entry.getKey() instanceof String rawKey)) {
                warnings.add("Ignoring a tier with a non-text key: " + entry.getKey());
                continue;
            }
            String key = rawKey.trim();
            if (key.isEmpty()) {
                warnings.add("Ignoring a tier with a blank key.");
                continue;
            }

            Tier known = Tier.parse(key).orElse(null);
            TierRow target;
            if (known != null) {
                target = list.row(known);
            } else {
                String extraKey = key.toLowerCase(Locale.ROOT);
                target = extraRows.get(extraKey);
                if (target == null) {
                    target = new TierRow(key);
                    extraRows.put(extraKey, target);
                }
            }

            Object value = entry.getValue();
            if (!(value instanceof List<?> rawList)) {
                warnings.add("Tier '" + key + "' is not a list of player names - ignored.");
                continue;
            }

            for (Object element : rawList) {
                if (!(element instanceof String rawName)) {
                    warnings.add("Tier '" + key + "': ignoring non-text entry"
                            + (element == null ? "" : " '" + element + "'") + ".");
                    continue;
                }
                String name = rawName.trim();
                if (name.isEmpty()) {
                    warnings.add("Tier '" + key + "': ignoring a blank player name.");
                    continue;
                }
                String nameKey = name.toLowerCase(Locale.ROOT);
                String existingTier = seen.get(nameKey);
                if (existingTier != null) {
                    warnings.add("Duplicate player '" + name + "' (already in " + existingTier + ") - ignored.");
                    continue;
                }
                seen.put(nameKey, target.name());
                target.addPlayer(name);
                list.index.put(nameKey, target);
            }
        }

        // Unknown tiers go after the known ones, in file order.
        for (TierRow extra : extraRows.values()) {
            list.rows.add(extra);
        }
        return new LoadResult(list, warnings);
    }
}
