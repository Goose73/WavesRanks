package dev.goose73.wavesranks.logic;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The fixed Waves SMP tiers, in display order (top to bottom).
 * Pure data - no Bukkit/Paper types so it can be unit tested.
 */
public enum Tier {
    S("s", "S", "#a27ef5", "PURPLE"),
    HIGH_A("high_a", "High A", "#5b8def", "BLUE"),
    LOW_A("low_a", "Low A", "#9bc1ff", "LIGHT_BLUE"),
    HIGH_B("high_b", "High B", "#4fc3d0", "CYAN"),
    LOW_B("low_b", "Low B", "#93e0e8", "LIGHT_BLUE"),
    HIGH_C("high_c", "High C", "#58c96a", "GREEN"),
    LOW_C("low_c", "Low C", "#9be8a5", "LIME"),
    HIGH_D("high_d", "High D", "#e6d84f", "YELLOW"),
    // No pale-yellow pane exists in Minecraft, white reads as the light tint.
    LOW_D("low_d", "Low D", "#f5efa0", "WHITE"),
    HIGH_E("high_e", "High E", "#eb9a45", "ORANGE"),
    // Same trick for pale orange.
    LOW_E("low_e", "Low E", "#f7c992", "WHITE"),
    HIGH_F("high_f", "High F", "#e05656", "RED"),
    LOW_F("low_f", "Low F", "#f2a0a0", "PINK");

    /** Normalised key (slug and display name) -> tier, for parsing. */
    private static final Map<String, Tier> BY_KEY = new HashMap<>();

    static {
        for (Tier tier : values()) {
            BY_KEY.put(normalise(tier.slug), tier);
            BY_KEY.put(normalise(tier.displayName), tier);
        }
    }

    private final String slug;
    private final String displayName;
    private final String hexColour;
    private final String glassHint;

    Tier(String slug, String displayName, String hexColour, String glassHint) {
        this.slug = slug;
        this.displayName = displayName;
        this.hexColour = hexColour;
        this.glassHint = glassHint;
    }

    /** Machine-friendly id, e.g. "high_a". */
    public String slug() {
        return slug;
    }

    /** Human-readable name shown in chat/GUI, e.g. "High A". */
    public String displayName() {
        return displayName;
    }

    /** Hex colour with leading '#', e.g. "#5b8def". */
    public String hexColour() {
        return hexColour;
    }

    /** Dye colour hint for the GUI glass pane, e.g. "BLUE" (maps to BLUE_STAINED_GLASS_PANE). */
    public String glassHint() {
        return glassHint;
    }

    /**
     * Parses a tier from a slug ({@code high_a}), display name ({@code High A})
     * or no-underscore form ({@code higha}), ignoring case. Empty if unknown.
     */
    public static Optional<Tier> parse(String input) {
        if (input == null) {
            return Optional.empty();
        }
        String key = normalise(input);
        if (key.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_KEY.get(key));
    }

    /** Lowercases and strips spaces/underscores/hyphens so all forms collide. */
    private static String normalise(String input) {
        return input.trim().toLowerCase(Locale.ROOT)
                .replace(" ", "")
                .replace("_", "")
                .replace("-", "");
    }
}
