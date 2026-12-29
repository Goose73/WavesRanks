package dev.goose73.wavesranks.logic;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the Mojang HTTP responses used for head skins (pure logic - no
 * Bukkit types - so it can be unit tested with captured fixtures). Mojang
 * serves both compact and pretty-printed JSON, so every pattern tolerates
 * arbitrary whitespace.
 */
public final class MojangSkinParser {

    /** A Mojang account: undashed 32-hex UUID plus canonical name. */
    public record Account(String id, String name) {
    }

    /** A resolved skin texture: its URL and whether it is the slim model. */
    public record Skin(String url, boolean slim) {
    }

    private static final Pattern ACCOUNT_ID =
            Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F]{32})\"");
    private static final Pattern ACCOUNT_NAME =
            Pattern.compile("\"name\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern TEXTURES_VALUE =
            Pattern.compile("\"name\"\\s*:\\s*\"textures\"[\\s\\S]*?\"value\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern TEXTURES_VALUE_REVERSED =
            Pattern.compile("\"value\"\\s*:\\s*\"([^\"]+)\"[\\s\\S]*?\"name\"\\s*:\\s*\"textures\"");
    private static final Pattern SKIN_URL =
            Pattern.compile("\"url\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern SLIM_MODEL =
            Pattern.compile("\"model\"\\s*:\\s*\"slim\"", Pattern.CASE_INSENSITIVE);

    /** Only textures.minecraft.net URLs are handed to the profile. */
    private static final String TEXTURES_HOST = "http://textures.minecraft.net/";
    private static final String TEXTURES_HOST_SECURE = "https://textures.minecraft.net/";

    private MojangSkinParser() {
    }

    /** Parses the api.mojang.com account body (empty when malformed). */
    public static Optional<Account> parseAccount(String json) {
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        Matcher id = ACCOUNT_ID.matcher(json);
        Matcher name = ACCOUNT_NAME.matcher(json);
        if (!id.find() || !name.find()) {
            return Optional.empty();
        }
        return Optional.of(new Account(id.group(1).toLowerCase(Locale.ROOT), name.group(1)));
    }

    /** Parses a sessionserver profile body down to the SKIN url + slim flag. */
    public static Optional<Skin> parseSessionProfile(String json) {
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        String value = findTexturesValue(json);
        if (value == null) {
            return Optional.empty();
        }
        return skinFromTexturesValue(value);
    }

    /** The base64 "value" of the textures property (null when missing). */
    private static String findTexturesValue(String json) {
        Matcher forward = TEXTURES_VALUE.matcher(json);
        if (forward.find()) {
            return forward.group(1);
        }
        Matcher reversed = TEXTURES_VALUE_REVERSED.matcher(json);
        if (reversed.find()) {
            return reversed.group(1);
        }
        return null;
    }

    /** Base64 textures value to SKIN url + slim flag (empty when unusable). */
    public static Optional<Skin> skinFromTexturesValue(String base64Value) {
        if (base64Value == null || base64Value.isBlank()) {
            return Optional.empty();
        }
        String decoded;
        try {
            decoded = new String(Base64.getDecoder().decode(base64Value), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return Optional.empty(); // malformed base64
        }
        return parseTexturesJson(decoded);
    }

    /** Reads the SKIN block out of the decoded textures JSON. */
    private static Optional<Skin> parseTexturesJson(String json) {
        int skinKey = json.indexOf("\"SKIN\"");
        if (skinKey < 0) {
            return Optional.empty(); // no SKIN entry (e.g. textures:{})
        }
        int open = json.indexOf('{', skinKey);
        if (open < 0) {
            return Optional.empty();
        }
        int close = matchingBrace(json, open);
        if (close < 0) {
            return Optional.empty();
        }
        String block = json.substring(open, close + 1);

        Matcher url = SKIN_URL.matcher(block);
        if (!url.find()) {
            return Optional.empty();
        }
        String textureUrl = url.group(1);
        if (!textureUrl.startsWith(TEXTURES_HOST) && !textureUrl.startsWith(TEXTURES_HOST_SECURE)) {
            return Optional.empty(); // unexpected host - never hand odd URLs to the profile
        }
        boolean slim = SLIM_MODEL.matcher(block).find();
        return Optional.of(new Skin(textureUrl, slim));
    }

    /** Index of the '}' matching the '{' at open (braces here are structural). */
    private static int matchingBrace(String text, int open) {
        int depth = 0;
        for (int i = open; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }
}
