package dev.goose73.wavesranks.logic;

import java.util.ArrayList;
import java.util.List;

/**
 * One row of the tier list: either a known {@link Tier}, or a custom tier name
 * found in tierlist.yml (rendered with the fallback grey colour).
 */
public final class TierRow {

    /** Colour used for custom tiers that are not in the enum. */
    public static final String FALLBACK_HEX = "#9e9e9e";

    private final Tier tier;
    private final String name;
    private final List<String> players = new ArrayList<>();

    /** Row for one of the known tiers. */
    public TierRow(Tier tier) {
        this.tier = tier;
        this.name = tier.displayName();
    }

    /** Row for an unknown/custom tier from the config file. */
    public TierRow(String customName) {
        this.tier = null;
        this.name = customName;
    }

    /** The known tier, or null for a custom row. */
    public Tier tier() {
        return tier;
    }

    /** Display name of the row. */
    public String name() {
        return name;
    }

    /** True when this row maps to a known {@link Tier}. */
    public boolean isKnown() {
        return tier != null;
    }

    /** Row colour: the tier's hex colour, or the grey fallback for custom rows. */
    public String hexColour() {
        return tier != null ? tier.hexColour() : FALLBACK_HEX;
    }

    /** Player names in this row, in order (unmodifiable copy). */
    public List<String> players() {
        return List.copyOf(players);
    }

    /** How many players are in this row. */
    public int size() {
        return players.size();
    }

    /** MiniMessage snippet: the coloured bold row name, safe to inline in messages. */
    public String snippet() {
        return TierNames.snippet(hexColour(), name);
    }

    // ------------------------------------------------- package internals (TierList)

    void addPlayer(String playerName) {
        players.add(playerName);
    }

    boolean removePlayerIgnoreCase(String playerName) {
        return players.removeIf(existing -> existing.equalsIgnoreCase(playerName));
    }

    boolean containsIgnoreCase(String playerName) {
        for (String existing : players) {
            if (existing.equalsIgnoreCase(playerName)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String toString() {
        return name + players;
    }
}
