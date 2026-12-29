package dev.goose73.wavesranks.logic;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Fixtures are real responses captured from Mojang's APIs on 29 Dec 2026:
 * Notch (classic skin) and Aeolia (slim skin with metadata).
 */
class MojangSkinParserTest {

    // Real api.mojang.com response for Notch (pretty-printed with spaces).
    private static final String ACCOUNT_JSON = """
            {
              "id" : "069a79f444e94726a5befca90e38aaf5",
              "name" : "Notch"
            }""";

    private static final String NOTCH_SKIN_URL =
            "http://textures.minecraft.net/texture/292009a4925b58f02c77dadc3ecef07ea4c7472f64e0fdc32ce5522489362680";

    // Real sessionserver response for Notch: classic skin, no metadata block.
    private static final String NOTCH_SESSION_JSON = """
            {
              "id" : "069a79f444e94726a5befca90e38aaf5",
              "name" : "Notch",
              "properties" : [ {
                "name" : "textures",
                "value" : "ewogICJ0aW1lc3RhbXAiIDogMTc5ODU1MDAwMjAwMSwKICAicHJvZmlsZUlkIiA6ICIwNjlhNzlmNDQ0ZTk0NzI2YTViZWZjYTkwZTM4YWFmNSIsCiAgInByb2ZpbGVOYW1lIiA6ICJOb3RjaCIsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS8yOTIwMDlhNDkyNWI1OGYwMmM3N2RhZGMzZWNlZjA3ZWE0Yzc0NzJmNjRlMGZkYzMyY2U1NTIyNDg5MzYyNjgwIgogICAgfQogIH0KfQ=="
              } ],
              "profileActions" : [ ]
            }""";

    // Real base64 textures value for the Aeolia account: slim model + metadata.
    private static final String SLIM_VALUE =
            "ewogICJ0aW1lc3RhbXAiIDogMTc5ODU1MDAwMTkxNSwKICAicHJvZmlsZUlkIiA6ICJlY2UwY2I1MzNjZjA0ZWEzOGE2ZDc4MTU1MjAwNzkzMCIsCiAgInByb2ZpbGVOYW1lIiA6ICJBZW9saWEiLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNjBkNWJlN2I1OTg5N2ZlMjA4ZDAxNDY5ZGM2M2JlNWM2YjY5OTlkNDhhMzZjNGE4MDg5NjBkZTZiN2U0YTFmZCIsCiAgICAgICJtZXRhZGF0YSIgOiB7CiAgICAgICAgIm1vZGVsIiA6ICJzbGltIgogICAgICB9CiAgICB9CiAgfQp9";
    private static final String SLIM_SKIN_URL =
            "http://textures.minecraft.net/texture/60d5be7b59897fe208d01469dc63be5c6b6999d48a36c4a808960de6b7e4a1fd";

    private static String encodeJson(String json) {
        return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------ account

    @Test
    void parsesRealAccountResponse() {
        MojangSkinParser.Account account = MojangSkinParser.parseAccount(ACCOUNT_JSON).orElseThrow();
        assertEquals("069a79f444e94726a5befca90e38aaf5", account.id());
        assertEquals("Notch", account.name());
    }

    @Test
    void parsesCompactAccountResponse() {
        MojangSkinParser.Account account = MojangSkinParser.parseAccount(
                "{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"name\":\"Notch\"}").orElseThrow();
        assertEquals("069a79f444e94726a5befca90e38aaf5", account.id());
        assertEquals("Notch", account.name());
    }

    @Test
    void malformedAccountResponsesAreRejected() {
        assertTrue(MojangSkinParser.parseAccount(null).isEmpty());
        assertTrue(MojangSkinParser.parseAccount("").isEmpty());
        assertTrue(MojangSkinParser.parseAccount("{\"id\":\"not-a-uuid\",\"name\":\"X\"}").isEmpty());
        assertTrue(MojangSkinParser.parseAccount("{\"name\":\"Notch\"}").isEmpty());
    }

    // ------------------------------------------------------------------ session

    @Test
    void parsesClassicSkinFromRealSessionResponse() {
        MojangSkinParser.Skin skin = MojangSkinParser.parseSessionProfile(NOTCH_SESSION_JSON).orElseThrow();
        assertEquals(NOTCH_SKIN_URL, skin.url());
        assertFalse(skin.slim());
    }

    @Test
    void parsesSlimSkinFromCompactResponseWithReversedPropertyOrder() {
        // "value" before "name" in the property object, compact spacing
        String json = "{\"id\":\"ece0cb533cf04ea38a6d781552007930\",\"name\":\"Aeolia\","
                + "\"properties\":[{\"value\":\"" + SLIM_VALUE + "\",\"name\":\"textures\"}]}";
        MojangSkinParser.Skin skin = MojangSkinParser.parseSessionProfile(json).orElseThrow();
        assertEquals(SLIM_SKIN_URL, skin.url());
        assertTrue(skin.slim());
    }

    @Test
    void missingTexturesPropertyIsRejected() {
        assertTrue(MojangSkinParser.parseSessionProfile(
                "{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"name\":\"Notch\",\"properties\":[]}").isEmpty());
        assertTrue(MojangSkinParser.parseSessionProfile(null).isEmpty());
        assertTrue(MojangSkinParser.parseSessionProfile("").isEmpty());
    }

    @Test
    void missingSkinEntryIsRejected() {
        String value = encodeJson("{\"textures\":{}}");
        assertTrue(MojangSkinParser.skinFromTexturesValue(value).isEmpty());
    }

    @Test
    void malformedBase64IsRejected() {
        assertTrue(MojangSkinParser.skinFromTexturesValue("!!!not-base64!!!").isEmpty());
        assertTrue(MojangSkinParser.skinFromTexturesValue(null).isEmpty());
        assertTrue(MojangSkinParser.skinFromTexturesValue("").isEmpty());
    }

    @Test
    void nonTextureUrlsAreRejected() {
        String value = encodeJson(
                "{\"textures\":{\"SKIN\":{\"url\":\"http://evil.example.com/texture/x\"}}}");
        assertTrue(MojangSkinParser.skinFromTexturesValue(value).isEmpty());
    }

    @Test
    void skinWithoutUrlIsRejected() {
        String value = encodeJson("{\"textures\":{\"SKIN\":{\"metadata\":{\"model\":\"slim\"}}}}");
        assertTrue(MojangSkinParser.skinFromTexturesValue(value).isEmpty());
    }
}
