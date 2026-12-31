package dev.goose73.wavesranks.logic;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Which staff tags each player has. Pure logic - no Bukkit/Paper types.
 * Player names are matched case-insensitively; a player can hold more than
 * one staff tag (e.g. admin + tier tester).
 */
public final class StaffTagAssignments {

    /** lowercase name -> name as written. */
    private final Map<String, String> names = new LinkedHashMap<>();
    /** lowercase name -> tags (never empty - entries are dropped when the last tag goes). */
    private final Map<String, EnumSet<StaffTag>> tags = new HashMap<>();

    /** Adds a tag to the player. Returns true when it was newly added. */
    public boolean add(String player, StaffTag tag) {
        if (player == null || tag == null) {
            return false;
        }
        String name = player.trim();
        if (name.isEmpty()) {
            return false;
        }
        String key = name.toLowerCase(Locale.ROOT);
        names.putIfAbsent(key, name);
        return tags.computeIfAbsent(key, k -> EnumSet.noneOf(StaffTag.class)).add(tag);
    }

    /** Removes a tag from the player. Returns true when the player had it. */
    public boolean remove(String player, StaffTag tag) {
        if (player == null || tag == null) {
            return false;
        }
        String key = player.trim().toLowerCase(Locale.ROOT);
        EnumSet<StaffTag> set = tags.get(key);
        if (set == null || !set.remove(tag)) {
            return false;
        }
        if (set.isEmpty()) {
            tags.remove(key);
            names.remove(key);
        }
        return true;
    }

    /** The player's tags, in enum order (empty set when they have none). */
    public Set<StaffTag> tagsOf(String player) {
        if (player == null) {
            return EnumSet.noneOf(StaffTag.class);
        }
        EnumSet<StaffTag> set = tags.get(player.trim().toLowerCase(Locale.ROOT));
        return set == null ? EnumSet.noneOf(StaffTag.class) : EnumSet.copyOf(set);
    }

    /** True when the player has this tag. */
    public boolean has(String player, StaffTag tag) {
        if (player == null || tag == null) {
            return false;
        }
        EnumSet<StaffTag> set = tags.get(player.trim().toLowerCase(Locale.ROOT));
        return set != null && set.contains(tag);
    }

    /** Players holding a tag, in insertion order (names as written). */
    public List<String> playersWith(StaffTag tag) {
        List<String> out = new ArrayList<>();
        if (tag == null) {
            return out;
        }
        for (Map.Entry<String, EnumSet<StaffTag>> entry : tags.entrySet()) {
            if (entry.getValue().contains(tag)) {
                out.add(names.get(entry.getKey()));
            }
        }
        return out;
    }

    /** Every player with at least one staff tag, in insertion order (names as written). */
    public List<String> allPlayers() {
        return new ArrayList<>(names.values());
    }

    /** True when nobody has any staff tag. */
    public boolean isEmpty() {
        return tags.isEmpty();
    }

    /** Player display name -> list of tag ids (enum order), fresh lists, for saving to YAML. */
    public LinkedHashMap<String, List<String>> toSectionMap() {
        LinkedHashMap<String, List<String>> map = new LinkedHashMap<>();
        for (Map.Entry<String, EnumSet<StaffTag>> entry : tags.entrySet()) {
            if (entry.getValue().isEmpty()) {
                continue;
            }
            List<String> ids = new ArrayList<>();
            for (StaffTag tag : entry.getValue()) {
                ids.add(tag.id());
            }
            map.put(names.get(entry.getKey()), ids);
        }
        return map;
    }

    /** Result of loading a YAML players section: the rebuilt assignments plus warnings. */
    public record LoadResult(StaffTagAssignments assignments, List<String> warnings) {
    }

    /**
     * Rebuilds the assignments from a YAML players section (player name ->
     * list of tag ids, or a single tag id string). Unknown tag ids, blank
     * names and odd values are skipped with a warning.
     */
    public static LoadResult load(Map<?, ?> section) {
        StaffTagAssignments out = new StaffTagAssignments();
        List<String> warnings = new ArrayList<>();
        if (section == null || section.isEmpty()) {
            return new LoadResult(out, warnings);
        }
        for (Map.Entry<?, ?> entry : section.entrySet()) {
            if (!(entry.getKey() instanceof String rawName)) {
                warnings.add("Ignoring a staff tag entry with a non-text player name: " + entry.getKey());
                continue;
            }
            String name = rawName.trim();
            if (name.isEmpty()) {
                warnings.add("Ignoring a staff tag entry with a blank player name.");
                continue;
            }
            List<?> rawIds;
            Object value = entry.getValue();
            if (value instanceof List<?> list) {
                rawIds = list;
            } else if (value instanceof String single) {
                rawIds = List.of(single);
            } else {
                warnings.add("Staff tags for '" + name + "' are not a list - ignored.");
                continue;
            }
            for (Object element : rawIds) {
                if (!(element instanceof String rawTag)) {
                    warnings.add("Staff tags for '" + name + "': ignoring non-text entry"
                            + (element == null ? "" : " '" + element + "'") + ".");
                    continue;
                }
                StaffTag tag = StaffTag.parse(rawTag).orElse(null);
                if (tag == null) {
                    warnings.add("Staff tags for '" + name + "': unknown tag '" + rawTag + "' - ignored.");
                    continue;
                }
                out.add(name, tag);
            }
        }
        return new LoadResult(out, warnings);
    }
}
