package dev.goose73.wavesranks.logic;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The staff tags managed by the plugin, in display-priority order (highest
 * first). They are separate from the competitive tiers: a player can hold a
 * competitive tier and a staff tag at the same time. Pure data - no
 * Bukkit/Paper types so it can be unit tested.
 *
 * <p>The default priorities sit above the competitive tier prefix priority
 * (1000) so OWNER/ADMIN/STAFF/TIER TESTER win over the tier tag in LuckPerms,
 * while the player keeps their competitive tier group.</p>
 */
public enum StaffTag {
    OWNER("owner", "OWNER", "#f5c542", 4000, "owner"),
    ADMIN("admin", "ADMIN", "#e05a5a", 3000, "admin"),
    STAFF("staff", "STAFF", "#4fc3d0", 2000, "staff"),
    TIER_TESTER("tier_tester", "TIER TESTER", "#b07bd6", 1500, "tier_tester");

    /** Normalised key (id, label and no-space/underscore forms) -> tag. */
    private static final Map<String, StaffTag> BY_KEY = new HashMap<>();

    static {
        for (StaffTag tag : values()) {
            BY_KEY.put(normalise(tag.id), tag);
            BY_KEY.put(normalise(tag.label), tag);
        }
    }

    private final String id;
    private final String label;
    private final String defaultHex;
    private final int defaultPriority;
    private final String defaultGroup;

    StaffTag(String id, String label, String defaultHex, int defaultPriority, String defaultGroup) {
        this.id = id;
        this.label = label;
        this.defaultHex = defaultHex;
        this.defaultPriority = defaultPriority;
        this.defaultGroup = defaultGroup;
    }

    /** Machine-friendly id, e.g. "tier_tester". */
    public String id() {
        return id;
    }

    /** Text shown in the tag, e.g. "TIER TESTER". */
    public String label() {
        return label;
    }

    /** Default hex colour with leading '#'. */
    public String defaultHex() {
        return defaultHex;
    }

    /** Default LuckPerms prefix/suffix priority. */
    public int defaultPriority() {
        return defaultPriority;
    }

    /** Default LuckPerms group name (reused if it already exists on the server). */
    public String defaultGroup() {
        return defaultGroup;
    }

    /**
     * Parses a staff tag from its id ({@code tier_tester}), label
     * ({@code TIER TESTER}) or no-underscore/no-space form ({@code tiertester}),
     * ignoring case. Empty if unknown.
     */
    public static Optional<StaffTag> parse(String input) {
        if (input == null) {
            return Optional.empty();
        }
        String key = normalise(input);
        if (key.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_KEY.get(key));
    }

    /** All staff tag ids in enum order, e.g. {@code owner, admin, staff, tier_tester}. */
    public static String idsString() {
        StringBuilder sb = new StringBuilder();
        for (StaffTag tag : values()) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(tag.id);
        }
        return sb.toString();
    }

    /** Lowercases and strips spaces/underscores/hyphens so all forms collide. */
    private static String normalise(String input) {
        return input.trim().toLowerCase(Locale.ROOT)
                .replace(" ", "")
                .replace("_", "")
                .replace("-", "");
    }
}
