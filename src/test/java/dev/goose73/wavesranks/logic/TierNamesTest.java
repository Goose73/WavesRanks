package dev.goose73.wavesranks.logic;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TierNamesTest {

    private static String plain(String minimessage) {
        Component component = net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(minimessage);
        return PlainTextComponentSerializer.plainText().serialize(component);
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
