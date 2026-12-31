package dev.goose73.wavesranks.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TierTagFormatTest {

    @Test
    void fillsHexAndTierTokens() {
        assertEquals("&#a27ef5[S] &r",
                TierTagFormat.apply("&#{hex}[{tier}] &r", "#a27ef5", "S"));
        assertEquals("&#5b8def[High A] &r",
                TierTagFormat.apply("&#{hex}[{tier}] &r", "#5b8def", "High A"));
    }

    @Test
    void fillsSuffixFormat() {
        assertEquals(" &r&#5b8def[High A]",
                TierTagFormat.apply(" &r&#{hex}[{tier}]", "#5b8def", "High A"));
    }

    @Test
    void hexIsUsedWithoutTheHash() {
        assertEquals("&#5b8def[X]",
                TierTagFormat.apply("&#{hex}[{tier}]", "5b8def", "X"));
    }

    @Test
    void nullTemplateOrValuesAreSafe() {
        assertEquals("", TierTagFormat.apply(null, "#a27ef5", "S"));
        assertEquals("&#[]", TierTagFormat.apply("&#{hex}[{tier}]", null, null));
    }

    @Test
    void everyTierProducesATag() {
        for (Tier tier : Tier.values()) {
            String tag = TierTagFormat.apply("&#{hex}[{tier}] &r", tier.hexColour(), tier.displayName());
            assertFalse(tag.contains("{"), tier.name());
            assertTrue(tag.startsWith("&#" + tier.hexColour().substring(1) + "["), tier.name());
        }
    }

    @Test
    void everyTierProducesTheSuffixAppendedAfterStaffNames() {
        // Staff tags show before the name, and the tier is appended after it as
        // a suffix: [OWNER] M5ives [Low F]. Same template, suffix-format.
        for (Tier tier : Tier.values()) {
            String suffix = TierTagFormat.apply(" &r&#{hex}[{tier}]", tier.hexColour(), tier.displayName());
            assertFalse(suffix.contains("{"), tier.name());
            assertTrue(suffix.startsWith(" &r&#" + tier.hexColour().substring(1) + "["), tier.name());
            assertTrue(suffix.endsWith("[" + tier.displayName() + "]"), tier.name());
        }
        assertEquals(" &r&#f2a0a0[Low F]",
                TierTagFormat.apply(" &r&#{hex}[{tier}]", Tier.LOW_F.hexColour(), Tier.LOW_F.displayName()));
        assertEquals(" &r&#a27ef5[S]",
                TierTagFormat.apply(" &r&#{hex}[{tier}]", Tier.S.hexColour(), Tier.S.displayName()));
    }
}
