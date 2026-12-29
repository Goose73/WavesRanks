package dev.goose73.wavesranks.logic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TierTest {

    @Test
    void tiersAreInDisplayOrder() {
        Tier[] tiers = Tier.values();
        assertEquals(13, tiers.length);
        assertEquals("S", tiers[0].displayName());
        assertEquals("High A", tiers[1].displayName());
        assertEquals("Low F", tiers[12].displayName());
        assertEquals(List.of(
                "s", "high_a", "low_a", "high_b", "low_b", "high_c", "low_c",
                "high_d", "low_d", "high_e", "low_e", "high_f", "low_f"),
                TierNames.slugs());
    }

    @Test
    void parseAcceptsSlugDisplayAndNoUnderscoreForms() {
        assertEquals(Tier.HIGH_A, Tier.parse("high_a").orElseThrow());
        assertEquals(Tier.HIGH_A, Tier.parse("High A").orElseThrow());
        assertEquals(Tier.HIGH_A, Tier.parse("higha").orElseThrow());
        assertEquals(Tier.HIGH_A, Tier.parse("HIGH_A").orElseThrow());
        assertEquals(Tier.HIGH_A, Tier.parse(" high a ").orElseThrow());
        assertEquals(Tier.S, Tier.parse("s").orElseThrow());
        assertEquals(Tier.S, Tier.parse("S").orElseThrow());
        assertEquals(Tier.LOW_F, Tier.parse("lowf").orElseThrow());
        assertEquals(Tier.LOW_B, Tier.parse("LOW B").orElseThrow());
    }

    @Test
    void parseRejectsInvalidInput() {
        assertTrue(Tier.parse(null).isEmpty());
        assertTrue(Tier.parse("").isEmpty());
        assertTrue(Tier.parse("   ").isEmpty());
        assertTrue(Tier.parse("X").isEmpty());
        assertTrue(Tier.parse("High Z").isEmpty());
        assertTrue(Tier.parse("tier_s").isEmpty());
        assertTrue(Tier.parse("S tier").isEmpty());
    }

    @Test
    void tiersCarryColoursAndGlassHints() {
        for (Tier tier : Tier.values()) {
            assertTrue(tier.hexColour().matches("#[0-9a-fA-F]{6}"), tier.name() + " colour");
            assertFalse(tier.glassHint().isBlank(), tier.name() + " glass hint");
            assertFalse(tier.displayName().isBlank(), tier.name() + " display name");
        }
        assertEquals("#a27ef5", Tier.S.hexColour());
        assertEquals("PURPLE", Tier.S.glassHint());
        assertEquals("#5b8def", Tier.HIGH_A.hexColour());
        assertEquals("LIGHT_BLUE", Tier.LOW_A.glassHint());
    }

    @Test
    void slugsStringListsEveryTierInOrder() {
        assertEquals("s, high_a, low_a, high_b, low_b, high_c, low_c, high_d, low_d, "
                + "high_e, low_e, high_f, low_f", TierNames.slugsString());
    }
}
