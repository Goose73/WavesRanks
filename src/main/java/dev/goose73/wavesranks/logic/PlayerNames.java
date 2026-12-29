package dev.goose73.wavesranks.logic;

import java.util.regex.Pattern;

/** Minecraft user name validation (pure logic). */
public final class PlayerNames {

    /** Official Minecraft name rules: 1-16 letters, numbers or underscores. */
    private static final Pattern VALID = Pattern.compile("^[A-Za-z0-9_]{1,16}$");

    private PlayerNames() {
    }

    /** True when the name is a legal Minecraft username. */
    public static boolean isValid(String name) {
        return name != null && VALID.matcher(name).matches();
    }
}
