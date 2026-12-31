package dev.goose73.wavesranks.logic;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TierListTest {

    @Test
    void addAssignsPlayerToTier() {
        TierList list = new TierList();
        assertNull(list.set("Notch", Tier.HIGH_A));
        assertEquals("High A", list.tierOf("Notch"));
        assertEquals(List.of("Notch"), list.players(Tier.HIGH_A));
        assertEquals(List.of("Notch"), list.allPlayers());
    }

    @Test
    void setMovesPlayerAndReturnsPreviousTier() {
        TierList list = new TierList();
        list.set("Notch", Tier.HIGH_A);

        assertEquals("High A", list.set("Notch", Tier.LOW_C));
        assertEquals("Low C", list.tierOf("notch")); // lookup is case-insensitive
        assertEquals(List.of(), list.players(Tier.HIGH_A));
        assertEquals(List.of("Notch"), list.players(Tier.LOW_C)); // first spelling kept
        assertEquals(1, list.allPlayers().size());
    }

    @Test
    void setSameTierAgainDoesNotDuplicate() {
        TierList list = new TierList();
        list.set("Notch", Tier.S);
        assertEquals("S", list.set("Notch", Tier.S));
        assertEquals(1, list.row(Tier.S).size());
    }

    @Test
    void removeReturnsTierAndClearsPlayer() {
        TierList list = new TierList();
        list.set("Notch", Tier.S);

        assertEquals("S", list.remove("NOTCH"));
        assertNull(list.tierOf("Notch"));
        assertEquals(List.of(), list.players(Tier.S));
        assertNull(list.remove("Notch")); // second remove finds nothing
        assertNull(list.remove("Nobody"));
    }

    @Test
    void playerLivesInExactlyOneTier() {
        TierList list = new TierList();
        list.set("Bob", Tier.HIGH_B);
        list.set("bob", Tier.SUB_F); // same player, different case

        int rowsWithBob = 0;
        for (TierRow row : list.rows()) {
            if (row.containsIgnoreCase("Bob")) {
                rowsWithBob++;
            }
        }
        assertEquals(1, rowsWithBob);
        assertEquals("Sub F", list.tierOf("BOB"));
        assertEquals(1, list.allPlayers().size());
    }

    @Test
    void sTierMaxAtLimitBelowAndUnlimited() {
        TierList list = new TierList();
        list.set("P1", Tier.S);
        list.set("P2", Tier.S);

        // below the limit
        assertFalse(list.isFull(Tier.S, 3));
        assertTrue(list.canSet("P3", Tier.S, 3));

        list.set("P3", Tier.S);

        // at the limit
        assertTrue(list.isFull(Tier.S, 3));
        assertFalse(list.canSet("P4", Tier.S, 3));

        // unlimited (0 and negative)
        assertFalse(list.isFull(Tier.S, 0));
        assertTrue(list.canSet("P4", Tier.S, 0));
        assertFalse(list.isFull(Tier.S, -1));
        assertTrue(list.canSet("P4", Tier.S, -1));
    }

    @Test
    void movingWithinFullSDoesNotCountAgainstItself() {
        TierList list = new TierList();
        list.set("P1", Tier.S);
        list.set("P2", Tier.S);
        list.set("P3", Tier.S);
        assertTrue(list.isFull(Tier.S, 3));

        // P1 is already in S, so re-setting them is allowed even though S is full
        assertTrue(list.canSet("P1", Tier.S, 3));
        assertEquals("S", list.set("P1", Tier.S));
        assertEquals(3, list.row(Tier.S).size());

        // anyone else is still blocked
        assertFalse(list.canSet("P4", Tier.S, 3));
    }

    @Test
    void otherTiersAreNeverCapped() {
        TierList list = new TierList();
        for (int i = 0; i < 10; i++) {
            list.set("Player" + i, Tier.HIGH_A);
        }
        assertFalse(list.isFull(Tier.HIGH_A, 3));
        assertTrue(list.canSet("Extra", Tier.HIGH_A, 3));
        assertEquals(10, list.players(Tier.HIGH_A).size());
    }

    @Test
    void rowsExposeOrderedDataForRendering() {
        TierList list = new TierList();
        list.set("Top", Tier.S);
        list.set("Bottom", Tier.SUB_F);

        List<TierRow> rows = list.rows();
        assertEquals(12, rows.size());
        assertEquals(Tier.S, rows.get(0).tier());
        assertEquals("S", rows.get(0).name());
        assertEquals("Low F", rows.get(10).name());
        assertEquals("Sub F", rows.get(11).name());
        assertEquals(Tier.SUB_F, rows.get(11).tier());
        assertEquals(List.of("Top"), rows.get(0).players());
        assertEquals(List.of("Bottom"), rows.get(11).players());
        assertEquals(1, rows.get(11).size());
    }

    @Test
    void subFTierCanBeSetAndMovedTo() {
        TierList list = new TierList();
        assertNull(list.set("Notch", Tier.SUB_F));
        assertEquals("Sub F", list.tierOf("Notch"));
        assertEquals(List.of("Notch"), list.players(Tier.SUB_F));
        assertEquals(1, list.allPlayers().size());
    }

    @Test
    void movingFromHighFToSubF() {
        TierList list = new TierList();
        list.set("Notch", Tier.HIGH_F);

        assertEquals("High F", list.set("Notch", Tier.SUB_F));
        assertEquals("Sub F", list.tierOf("notch"));
        assertEquals(List.of(), list.players(Tier.HIGH_F));
        assertEquals(List.of("Notch"), list.players(Tier.SUB_F));
        assertEquals(1, list.allPlayers().size());
    }

    @Test
    void onlyTheSCapIsAffectedByAddingSubF() {
        TierList list = new TierList();
        list.set("P1", Tier.S);
        list.set("P2", Tier.S);
        list.set("P3", Tier.S); // S is full at 3

        // S cap behaviour is unchanged
        assertFalse(list.canSet("P4", Tier.S, 3));
        assertTrue(list.isFull(Tier.S, 3));

        // every other tier (including the new Sub F) is never capped
        assertTrue(list.canSet("P4", Tier.SUB_F, 3));
        assertFalse(list.isFull(Tier.SUB_F, 3));
        assertTrue(list.canSet("P4", Tier.LOW_F, 0));
    }

    @Test
    void isRemovedLegacyTierNameRecognisesTheOldETiersOnly() {
        assertTrue(TierList.isRemovedLegacyTierName("High E"));
        assertTrue(TierList.isRemovedLegacyTierName("Low E"));
        assertTrue(TierList.isRemovedLegacyTierName("high_e"));
        assertTrue(TierList.isRemovedLegacyTierName("low e"));

        assertFalse(TierList.isRemovedLegacyTierName("High F"));
        assertFalse(TierList.isRemovedLegacyTierName("Sub F"));
        assertFalse(TierList.isRemovedLegacyTierName("High E2"));
        assertFalse(TierList.isRemovedLegacyTierName(null));
    }

    @Test
    void removeEmptyLegacyRowsDropsOnlyEmptyCustomRowsNamedLikeOldETiers() {
        // A v1.0.0 file: "High E" still has a player, "Low E" is empty, and an
        // unrelated empty custom row must never be dropped.
        Map<Object, Object> file = new LinkedHashMap<>();
        file.put("High E", List.of("X"));
        file.put("Low E", List.of());
        file.put("Unranked", List.of());
        TierList list = TierList.fromSectionMap(file).list();

        assertEquals(15, list.rows().size()); // 12 known + 3 custom
        assertEquals(2, list.removedLegacyRows().size());
        assertEquals(List.of("High E", "Low E"),
                list.removedLegacyRows().stream().map(TierRow::name).toList());

        // only the empty legacy row goes
        assertEquals(1, list.removeEmptyLegacyRows());
        assertEquals(14, list.rows().size());
        assertEquals(1, list.removedLegacyRows().size());
        assertEquals(List.of("X"), list.rowOf("X").players());
        assertEquals("High E", list.tierOf("X"));

        // the empty non-legacy custom row survives
        boolean unrankedKept = false;
        for (TierRow row : list.rows()) {
            if (row.name().equals("Unranked")) {
                unrankedKept = row.size() == 0;
            }
        }
        assertTrue(unrankedKept);

        // once its last player leaves, the legacy row goes too
        assertEquals("High E", list.remove("X"));
        assertEquals(1, list.removeEmptyLegacyRows());
        assertEquals(13, list.rows().size());

        // nothing left to drop
        assertEquals(0, list.removeEmptyLegacyRows());
    }

    @Test
    void savedTierListsUseIndependentListInstances() {
        // List.copyOf() returns one shared instance for every empty list; if
        // toSectionMap() leaked those, SnakeYAML would save the tiers file with
        // anchors/aliases (High A: &id001 [] / Low A: *id001).
        TierList list = new TierList();
        list.set("Alice", Tier.S);
        Map<String, List<String>> map = list.toSectionMap();

        List<String> highA = map.get("High A");
        List<String> lowA = map.get("Low A");
        List<String> highB = map.get("High B");
        assertNotSame(highA, lowA);
        assertNotSame(highA, highB);
        assertNotSame(lowA, highB);
        assertNotSame(map.get("S"), highA);

        // Mutating one saved list must not touch the others
        highA.add("Mallory");
        assertEquals(List.of(), lowA);
        assertEquals(List.of(), highB);
        assertEquals(List.of("Alice"), map.get("S"));
    }
}
