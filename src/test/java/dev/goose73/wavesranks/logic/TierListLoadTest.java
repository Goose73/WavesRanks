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

        assertEquals(14, names.size());
        // canonical order first, untouched by the file's ordering
        assertEquals("S", names.get(0));
        assertEquals("High A", names.get(1));
        // unknown tiers appended at the end in file order
        assertEquals("Weird Tier", names.get(12));
        assertEquals("Another One", names.get(13));

        TierRow extra = result.list().rows().get(12);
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

        assertEquals(12, result.list().rows().size());
        assertEquals(List.of("Top"), result.list().players(Tier.S));
        assertEquals(List.of(), result.list().players(Tier.LOW_F));
        assertEquals(List.of(), result.list().players(Tier.SUB_F));
        assertEquals(12, rowNames(result.list()).size());
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    void tierKeysAreMatchedCaseInsensitively() {
        Map<Object, Object> map = section(
                "high a", List.of("Bob"),   // lower-case display name
                "LOW_F", List.of("Zed"),    // upper-case display name
                "low b", List.of("Ann"));   // lower-case display name

        TierList.LoadResult result = TierList.fromSectionMap(map);

        assertEquals(12, result.list().rows().size()); // no extras - all matched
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
        assertEquals(12, result.list().rows().size());
    }

    @Test
    void emptyOrMissingSectionGivesEmptyList() {
        assertTrue(TierList.fromSectionMap(null).warnings().isEmpty());
        assertEquals(12, TierList.fromSectionMap(null).list().rows().size());
        assertEquals(12, TierList.fromSectionMap(Map.of()).list().rows().size());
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
                "High D", "Low D", "High F", "Low F", "Sub F"), keys);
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

    @Test
    void v100MapKeepsRemovedETiersAsCustomRowsWithTheirPlayers() {
        // A v1.0.0 tierlist.yml: 13 keys including the now-removed E tiers.
        Map<Object, Object> map = section(
                "S", List.of("Top"),
                "High A", List.of(), "Low A", List.of(),
                "High B", List.of(), "Low B", List.of(),
                "High C", List.of(), "Low C", List.of(),
                "High D", List.of(), "Low D", List.of(),
                "High E", List.of("X"),
                "Low E", List.of("Y"),
                "High F", List.of(), "Low F", List.of());

        TierList.LoadResult result = TierList.fromSectionMap(map);
        List<String> names = rowNames(result.list());

        assertTrue(result.warnings().isEmpty());
        assertEquals(14, names.size()); // 12 known + 2 legacy custom rows

        // known tiers in canonical order first
        assertEquals(List.of(
                "S", "High A", "Low A", "High B", "Low B", "High C", "Low C",
                "High D", "Low D", "High F", "Low F", "Sub F"),
                names.subList(0, 12));

        // legacy rows appended in file order, players preserved as written
        assertEquals("High E", names.get(12));
        assertEquals("Low E", names.get(13));
        TierRow highE = result.list().rows().get(12);
        TierRow lowE = result.list().rows().get(13);
        assertFalse(highE.isKnown());
        assertFalse(lowE.isKnown());
        assertEquals(TierRow.FALLBACK_HEX, highE.hexColour());
        assertEquals(List.of("X"), highE.players());
        assertEquals(List.of("Y"), lowE.players());

        // the players stay in their legacy rows - they are NOT reassigned
        assertEquals("High E", result.list().tierOf("X"));
        assertEquals("Low E", result.list().tierOf("Y"));
        assertEquals(List.of(), result.list().players(Tier.HIGH_F));
        assertEquals(List.of(), result.list().players(Tier.LOW_F));
        assertEquals(List.of("Top"), result.list().players(Tier.S));

        // both legacy rows are flagged for the store; empties are dropped later
        assertEquals(2, result.list().removedLegacyRows().size());
        assertEquals(0, result.list().removeEmptyLegacyRows()); // both still have players
    }

    @Test
    void emptyLegacyRowsStillAppearAsCustomRowsFromSectionMap() {
        // The store calls removeEmptyLegacyRows() before saving; fromSectionMap
        // itself keeps empty legacy rows as custom rows so nothing is lost early.
        Map<Object, Object> map = section("High E", List.of(), "S", List.of("Top"));

        TierList.LoadResult result = TierList.fromSectionMap(map);
        List<String> names = rowNames(result.list());

        assertTrue(result.warnings().isEmpty());
        assertEquals(13, names.size()); // 12 known + the empty legacy row
        assertEquals("High E", names.get(12));
        assertEquals(0, result.list().rows().get(12).size());
        assertEquals(1, result.list().removedLegacyRows().size());

        // the store removes it on the next save
        assertEquals(1, result.list().removeEmptyLegacyRows());
        assertEquals(12, result.list().rows().size());
        assertTrue(result.list().removedLegacyRows().isEmpty());
    }

    @Test
    void newFormatMapLoadsCleanWithNoWarningsAndNoCustomRows() {
        Map<Object, Object> map = section(
                "S", List.of("Top"),
                "High A", List.of(), "Low A", List.of(),
                "High B", List.of(), "Low B", List.of(),
                "High C", List.of(), "Low C", List.of(),
                "High D", List.of(), "Low D", List.of(),
                "High F", List.of(), "Low F", List.of(),
                "Sub F", List.of("Bottom"));

        TierList.LoadResult result = TierList.fromSectionMap(map);

        assertTrue(result.warnings().isEmpty());
        assertEquals(12, result.list().rows().size());
        assertEquals(rowNames(new TierList()), rowNames(result.list()));
        assertTrue(result.list().removedLegacyRows().isEmpty());
        assertEquals(0, result.list().removeEmptyLegacyRows());
        assertEquals(List.of("Top"), result.list().players(Tier.S));
        assertEquals(List.of("Bottom"), result.list().players(Tier.SUB_F));
        assertEquals("Sub F", result.list().tierOf("Bottom"));
    }
}
