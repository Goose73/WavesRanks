package dev.goose73.wavesranks.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkinProfilesTest {

    @Test
    void resolvedAccountWithTexturesIsUsable() {
        // Real account: lookup filled UUID + textures and isComplete() agrees
        assertTrue(SkinProfiles.isUsable(true, true, true));
    }

    @Test
    void unresolvedNameIsNotUsable() {
        // Fake name: no UUID ever resolved (isComplete() would also be false)
        assertFalse(SkinProfiles.isUsable(false, false, false));
        assertFalse(SkinProfiles.isUsable(false, true, false));
    }

    @Test
    void profileMissingTexturesOrCompletenessIsNotUsable() {
        assertFalse(SkinProfiles.isUsable(true, false, true)); // no texture data
        assertFalse(SkinProfiles.isUsable(true, true, false)); // platform says incomplete
        assertFalse(SkinProfiles.isUsable(false, true, true));
        assertFalse(SkinProfiles.isUsable(true, false, false));
    }
}
