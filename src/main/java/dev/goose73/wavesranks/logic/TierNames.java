package dev.goose73.wavesranks.logic;

import net.kyori.adventure.text.minimessage.MiniMessage;

import java.util.ArrayList;
import java.util.List;

/** Small formatting helpers for tier names (pure strings, no Bukkit/Paper). */
public final class TierNames {

    private TierNames() {
    }

    /** All tier slugs in display order, e.g. {@code s, high_a, low_a, ...}. */
    public static List<String> slugs() {
        List<String> out = new ArrayList<>();
        for (Tier tier : Tier.values()) {
            out.add(tier.slug());
        }
        return out;
    }

    /** Comma separated slugs for the unknown-tier message. */
    public static String slugsString() {
        return String.join(", ", slugs());
    }

    /**
     * MiniMessage snippet of a coloured bold tier name, e.g.
     * {@code <#5b8def><bold>High A</bold><reset>}. The name is escaped so
     * custom tier names from the config render literally.
     */
    public static String snippet(String hexColour, String displayName) {
        String hex = hexColour == null || hexColour.isBlank() ? TierRow.FALLBACK_HEX : hexColour;
        return "<" + hex + "><bold>" + escape(displayName) + "</bold><reset>";
    }

    /** Escapes MiniMessage tags so user-provided text renders literally. */
    public static String escape(String text) {
        if (text == null) {
            return "";
        }
        return MiniMessage.miniMessage().escapeTags(text);
    }
}
