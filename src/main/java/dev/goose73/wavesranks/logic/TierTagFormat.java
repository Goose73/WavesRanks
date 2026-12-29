package dev.goose73.wavesranks.logic;

/**
 * Builds the LuckPerms prefix/suffix tag text from the configured format
 * (pure logic - no LuckPerms or Bukkit types).
 */
public final class TierTagFormat {

    private TierTagFormat() {
    }

    /**
     * Fills the configured template, e.g. {@code "&#{hex}[{tier}] &r"} with
     * hex {@code #5b8def} and tier {@code "High A"} becomes
     * {@code "&#5b8def[High A] &r"}. The {@code {hex}} token is the colour
     * without the leading '#'.
     */
    public static String apply(String template, String hexColour, String tierName) {
        if (template == null) {
            return "";
        }
        String hex = hexColour == null ? "" : hexColour;
        if (hex.startsWith("#")) {
            hex = hex.substring(1);
        }
        String name = tierName == null ? "" : tierName;
        return template.replace("{hex}", hex).replace("{tier}", name);
    }
}
