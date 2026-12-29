package dev.goose73.wavesranks.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerNamesTest {

    @Test
    void validNamesPass() {
        assertTrue(PlayerNames.isValid("Notch"));
        assertTrue(PlayerNames.isValid("a"));
        assertTrue(PlayerNames.isValid("Player_123"));
        assertTrue(PlayerNames.isValid("A".repeat(16)));
    }

    @Test
    void invalidNamesFail() {
        assertFalse(PlayerNames.isValid(null));
        assertFalse(PlayerNames.isValid(""));
        assertFalse(PlayerNames.isValid(" "));
        assertFalse(PlayerNames.isValid("A".repeat(17)));
        assertFalse(PlayerNames.isValid("two words"));
        assertFalse(PlayerNames.isValid("dash-name"));
        assertFalse(PlayerNames.isValid("bad!name"));
        assertFalse(PlayerNames.isValid("<script>"));
    }
}
