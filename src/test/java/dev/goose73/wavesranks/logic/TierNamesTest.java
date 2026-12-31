package dev.goose73.wavesranks.logic;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TierNamesTest {

    private static String plain(String minimessage) {
        Component component = net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(minimessage);
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void slugsListHasTwelveTiersWithoutTheRemovedETiers() {
        assertEquals(List.of(
                "s", "high_a", "low_a", "high_b", "low_b", "high_c", "low_c",
                "high_d", "low_d", "high_f", "low_f", "sub_f"),
                TierNames.slugs());
        assertEquals(12, TierNames.slugs().size());
        assertFalse(TierNames.slugs().contains("high_e"));
        assertFalse(TierNames.slugs().contains("low_e"));
        assertEquals("sub_f", TierNames.slugs().get(TierNames.slugs().size() - 1));
    }

    @Test
    void slugsStringListsEveryTierInOrder() {
        assertEquals("s, high_a, low_a, high_b, low_b, high_c, low_c, high_d, low_d, "
                + "high_f, low_f, sub_f", TierNames.slugsString());
        assertTrue(TierNames.slugsString().contains("sub_f"));
        assertFalse(TierNames.slugsString().contains("high_e"));
    }

    @Test
    void snippetRendersTheTierNameInColour() {
        String snippet = TierNames.snippet("#5b8def", "High A");

        assertEquals("High A", plain(snippet));
        assertTrue(snippet.contains("<#5b8def>"));
        assertTrue(snippet.contains("<bold>"));
    }

    @Test
    void snippetEscapesTagsInCustomNames() {
        String snippet = TierNames.snippet(TierRow.FALLBACK_HEX, "<evil>name");

        // Must not blow up MiniMessage parsing and must render literally
        assertEquals("<evil>name", plain(snippet));
    }

    @Test
    void escapeKeepsNormalNamesUntouched() {
        assertEquals("Notch_42", TierNames.escape("Notch_42"));
        assertEquals("High A", TierNames.escape("High A"));
        assertEquals("", TierNames.escape(null));
    }

    @Test
    void fallbackColourIsUsedForBlankHex() {
        assertTrue(TierNames.snippet("", "X").startsWith("<" + TierRow.FALLBACK_HEX + ">"));
        assertTrue(TierNames.snippet(null, "X").startsWith("<" + TierRow.FALLBACK_HEX + ">"));
    }
}
