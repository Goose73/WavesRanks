package dev.goose73.wavesranks.logic;

/**
 * Decides whether a completed profile lookup produced a usable head skin.
 * Pure logic - no Bukkit types - so it can be unit tested.
 */
public final class SkinProfiles {

    private SkinProfiles() {
    }

    /**
     * A profile is usable when the lookup resolved it to a real account: it
     * has a UUID, carries texture data, and the platform reports it complete
     * (Paper's {@code isComplete()} means id + name + non-empty textures).
     * Fake names fail this and are shown as plain named heads.
     */
    public static boolean isUsable(boolean hasUuid, boolean hasTextures, boolean complete) {
        return hasUuid && hasTextures && complete;
    }
}
