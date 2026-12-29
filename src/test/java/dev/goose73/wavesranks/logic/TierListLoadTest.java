package dev.goose73.wavesranks.logic;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TierListLoadTest {

    private static Map<Object, Object> section(Object... keysAndValues) {
        Map<Object, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }

    private static List<String> rowNames(TierList list) {
        List<String> out = new ArrayList<>();
        for (TierRow row : list.rows()) {
            out.add(row.name());
        }
        return out;
    }

    @Test
    void unknownTiersAreAppendedAtTheEndInFileOrder() {
        Map<Object, Object> map = section(
                "Weird Tier", List.of("Alice"),
                "S", List.of("Top"),
                "Another One", List.of("Bob"),
                "High A", List.of("Carol"));

        TierList.LoadResult result = TierList.fromSectionMap(map);
        List<String> names = rowNames(result.list());

        assertEquals(15, names.size());
        // canonical order first, untouched by the file's ordering
        assertEquals("S", names.get(0));
        assertEquals("High A", names.get(1));
        // unknown tiers appended at the end in file order
        assertEquals("Weird Tier", names.get(13));
        assertEquals("Another One", names.get(14));

        TierRow extra = result.list().rows().get(13);
        assertFalse(extra.isKnown());
        assertEquals(TierRow.FALLBACK_HEX, extra.hexColour());
        assertEquals(List.of("Alice"), extra.players());
        assertTrue(result.warnings().isEmpty());

        assertEquals(List.of("Top"), result.list().players(Tier.S));
        assertEquals(List.of("Carol"), result.list().players(Tier.HIGH_A));
    }

    @Test
    void missingDefaultTiersAreReAddedEmpty() {
        TierList.LoadResult result = TierList.fromSectionMap(section("S", List.of("Top")));

        assertEquals(13, result.list().rows().size());
        assertEquals(List.of("Top"), result.list().players(Tier.S));
        assertEquals(List.of(), result.list().players(Tier.LOW_F));
        assertEquals(13, rowNames(result.list()).size());
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    void tierKeysAreMatchedCaseInsensitively() {
        Map<Object, Object> map = section(
                "high a", List.of("Bob"),   // lower-case display name
                "LOW_F", List.of("Zed"),    // upper-case display name
                "low b", List.of("Ann"));   // lower-case display name

        TierList.LoadResult result = TierList.fromSectionMap(map);

        assertEquals(13, result.list().rows().size()); // no extras - all matched
        assertEquals(List.of("Bob"), result.list().players(Tier.HIGH_A));
        assertEquals(List.of("Zed"), result.list().players(Tier.LOW_F));
        assertEquals(List.of("Ann"), result.list().players(Tier.LOW_B));
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    void blankAndNonStringEntriesAreIgnoredWithWarnings() {
        List<Object> mixed = new ArrayList<>();
        mixed.add("Bob");
        mixed.add("");
        mixed.add("   ");
        mixed.add(42);
        mixed.add(null);

        TierList.LoadResult result = TierList.fromSectionMap(section("High B", mixed));

        assertEquals(List.of("Bob"), result.list().players(Tier.HIGH_B));
        // blank, blank, non-string, null
        assertEquals(4, result.warnings().size());
    }

    @Test
    void duplicatePlayersAreDedupedToFirstOccurrence() {
        Map<Object, Object> map = section(
                "S", List.of("Bob", "bob"),   // duplicate within a tier
                "High A", List.of("BOB"));     // duplicate across tiers

        TierList.LoadResult result = TierList.fromSectionMap(map);

        assertEquals(List.of("Bob"), result.list().players(Tier.S));
        assertEquals(List.of(), result.list().players(Tier.HIGH_A));
        assertEquals(1, result.list().allPlayers().size());
        assertEquals(2, result.warnings().size());
    }

    @Test
    void nonListValuesAreIgnoredWithAWarning() {
        TierList.LoadResult result = TierList.fromSectionMap(section("High C", "not a list"));

        assertEquals(List.of(), result.list().players(Tier.HIGH_C));
        assertEquals(1, result.warnings().size());
        assertEquals(13, result.list().rows().size());
    }

    @Test
    void emptyOrMissingSectionGivesEmptyList() {
        assertTrue(TierList.fromSectionMap(null).warnings().isEmpty());
        assertEquals(13, TierList.fromSectionMap(null).list().rows().size());
        assertEquals(13, TierList.fromSectionMap(Map.of()).list().rows().size());
    }

    @Test
    void toSectionMapUsesCanonicalNamesAndOrder() {
        TierList list = new TierList();
        list.set("Alice", Tier.S);
        list.set("Bob", Tier.LOW_D);

        Map<String, List<String>> map = list.toSectionMap();
        List<String> keys = new ArrayList<>(map.keySet());

        assertEquals(List.of(
                "S", "High A", "Low A", "High B", "Low B", "High C", "Low C",
                "High D", "Low D", "High E", "Low E", "High F", "Low F"), keys);
        assertEquals(List.of("Alice"), map.get("S"));
        assertEquals(List.of("Bob"), map.get("Low D"));
        assertEquals(List.of(), map.get("High A"));
    }

    @Test
    void roundTripPreservesPlayersAndOrder() {
        TierList original = new TierList();
        original.set("Alice", Tier.S);
        original.set("Bob", Tier.LOW_D);
        original.set("Carol", Tier.HIGH_F);

        TierList reloaded = TierList.fromSectionMap(original.toSectionMap()).list();

        assertEquals(original.toSectionMap(), reloaded.toSectionMap());
        assertEquals("S", reloaded.tierOf("alice"));
        assertEquals("Low D", reloaded.tierOf("BOB"));
        assertEquals("High F", reloaded.tierOf("Carol"));
    }

    @Test
    void customTierRoundTripsThroughSaveAndLoad() {
        Map<Object, Object> map = section(
                "S", List.of("Alice"),
                "Unranked", List.of("Dave", "Eve"));

        TierList first = TierList.fromSectionMap(map).list();
        Map<String, List<String>> saved = first.toSectionMap();
        TierList second = TierList.fromSectionMap(saved).list();

        assertEquals(saved, second.toSectionMap());
        assertEquals("Unranked", second.tierOf("Dave"));
        assertEquals(TierRow.FALLBACK_HEX, second.rowOf("Eve").hexColour());
        assertFalse(second.rowOf("Eve").isKnown());
    }
}
