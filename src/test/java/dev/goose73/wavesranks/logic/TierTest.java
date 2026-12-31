package dev.goose73.wavesranks.logic;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TierTest {

    /** The v1.1.0 tier order: no E tiers, Sub F at the bottom. */
    private static final List<String> EXPECTED_SLUGS = List.of(
            "s", "high_a", "low_a", "high_b", "low_b", "high_c", "low_c",
            "high_d", "low_d", "high_f", "low_f", "sub_f");

    private static final List<String> EXPECTED_DISPLAY_NAMES = List.of(
            "S", "High A", "Low A", "High B", "Low B", "High C", "Low C",
            "High D", "Low D", "High F", "Low F", "Sub F");

    private static List<String> slugsOf(Tier[] tiers) {
        List<String> out = new ArrayList<>();
        for (Tier tier : tiers) {
            out.add(tier.slug());
        }
        return out;
    }

    private static List<String> displayNamesOf(Tier[] tiers) {
        List<String> out = new ArrayList<>();
        for (Tier tier : tiers) {
            out.add(tier.displayName());
        }
        return out;
    }

    @Test
    void tiersAreInDisplayOrder() {
        Tier[] tiers = Tier.values();
        assertEquals(12, tiers.length);
        assertEquals("S", tiers[0].displayName());
        assertEquals("High A", tiers[1].displayName());
        assertEquals("Sub F", tiers[11].displayName());
        assertEquals(EXPECTED_SLUGS, slugsOf(tiers));
    }

    @Test
    void displayNamesMatchTheSlugs() {
        assertEquals(EXPECTED_DISPLAY_NAMES, displayNamesOf(Tier.values()));
        assertEquals("sub_f", Tier.SUB_F.slug());
        assertEquals("Sub F", Tier.SUB_F.displayName());
        // The old E tiers are gone (the exact slug list above proves it)
        assertFalse(slugsOf(Tier.values()).contains("high_e"));
        assertFalse(slugsOf(Tier.values()).contains("low_e"));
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
    void parseAcceptsSubFForms() {
        assertEquals(Tier.SUB_F, Tier.parse("sub_f").orElseThrow());
        assertEquals(Tier.SUB_F, Tier.parse("Sub F").orElseThrow());
        assertEquals(Tier.SUB_F, Tier.parse("subf").orElseThrow());
        assertEquals(Tier.SUB_F, Tier.parse("SUB_F").orElseThrow());
        assertEquals(Tier.SUB_F, Tier.parse("sub f").orElseThrow());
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
    void parseRejectsTheRemovedETiers() {
        assertTrue(Tier.parse("high_e").isEmpty());
        assertTrue(Tier.parse("low_e").isEmpty());
        assertTrue(Tier.parse("High E").isEmpty());
        assertTrue(Tier.parse("Low E").isEmpty());
        assertTrue(Tier.parse("e").isEmpty());
        assertTrue(Tier.parse("zzz").isEmpty());
        assertTrue(Tier.parse(" ").isEmpty());
    }

    @Test
    void tiersCarryColoursAndGlassHints() {
        for (Tier tier : Tier.values()) {
            assertFalse(tier.hexColour().isBlank(), tier.name() + " colour");
            assertTrue(tier.hexColour().startsWith("#"), tier.name() + " colour");
            assertFalse(tier.glassHint().isBlank(), tier.name() + " glass hint");
            assertFalse(tier.displayName().isBlank(), tier.name() + " display name");
        }
        assertEquals("#a27ef5", Tier.S.hexColour());
        assertEquals("PURPLE", Tier.S.glassHint());
        assertEquals("#5b8def", Tier.HIGH_A.hexColour());
        assertEquals("LIGHT_BLUE", Tier.LOW_A.glassHint());
        // Added in v1.1.0
        assertEquals("#b85975", Tier.SUB_F.hexColour());
        assertEquals("BROWN", Tier.SUB_F.glassHint());
    }
}
