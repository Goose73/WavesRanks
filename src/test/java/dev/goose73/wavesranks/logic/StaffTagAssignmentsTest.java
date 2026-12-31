package dev.goose73.wavesranks.logic;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StaffTagAssignmentsTest {

    private static List<StaffTag> tags(StaffTagAssignments assignments, String player) {
        return new ArrayList<>(assignments.tagsOf(player));
    }

    @Test
    void addReturnsTrueOnlyWhenTheTagIsNew() {
        StaffTagAssignments assignments = new StaffTagAssignments();

        assertTrue(assignments.add("Steve", StaffTag.OWNER));
        assertFalse(assignments.add("Steve", StaffTag.OWNER)); // already held

        assertTrue(assignments.add("Steve", StaffTag.STAFF));
        assertFalse(assignments.add("Steve", StaffTag.STAFF));

        assertFalse(assignments.add(null, StaffTag.OWNER));
        assertFalse(assignments.add("   ", StaffTag.OWNER));
        assertFalse(assignments.add("Steve", null));
    }

    @Test
    void removeReturnsTrueOnlyWhenTheTagWasHeld() {
        StaffTagAssignments assignments = new StaffTagAssignments();
        assignments.add("Steve", StaffTag.OWNER);

        assertTrue(assignments.remove("Steve", StaffTag.OWNER));
        assertFalse(assignments.remove("Steve", StaffTag.OWNER)); // already gone
        assertFalse(assignments.remove("Nobody", StaffTag.OWNER));
        assertFalse(assignments.remove(null, StaffTag.OWNER));
        assertFalse(assignments.remove("Steve", null));
    }

    @Test
    void tagsOfReturnsEnumOrderedCopyOrEmptySet() {
        StaffTagAssignments assignments = new StaffTagAssignments();
        // added in reverse priority order - the set must still come back in enum order
        assignments.add("Steve", StaffTag.TIER_TESTER);
        assignments.add("Steve", StaffTag.OWNER);

        assertEquals(List.of(StaffTag.OWNER, StaffTag.TIER_TESTER), tags(assignments, "steve"));

        assertTrue(assignments.tagsOf("nobody").isEmpty());
        assertTrue(assignments.tagsOf(null).isEmpty());

        // a copy, not a live view
        List<StaffTag> snapshot = tags(assignments, "Steve");
        assignments.add("Steve", StaffTag.STAFF);
        assertEquals(2, snapshot.size());
        assertEquals(3, tags(assignments, "Steve").size());
    }

    @Test
    void hasChecksThePlayersTags() {
        StaffTagAssignments assignments = new StaffTagAssignments();
        assignments.add("Steve", StaffTag.OWNER);

        assertTrue(assignments.has("Steve", StaffTag.OWNER));
        assertTrue(assignments.has("steve", StaffTag.OWNER)); // case-insensitive
        assertFalse(assignments.has("Steve", StaffTag.ADMIN));
        assertFalse(assignments.has("Nobody", StaffTag.OWNER));
        assertFalse(assignments.has(null, StaffTag.OWNER));
        assertFalse(assignments.has("Steve", null));
    }

    @Test
    void playersWithReturnsNamesInInsertionOrderAsOriginallyWritten() {
        StaffTagAssignments assignments = new StaffTagAssignments();
        assignments.add("Mallory", StaffTag.STAFF);
        assignments.add("Dave", StaffTag.STAFF);
        assignments.add("Alex", StaffTag.STAFF);

        assertEquals(List.of("Mallory", "Dave", "Alex"), assignments.playersWith(StaffTag.STAFF));
        assertEquals(List.of(), assignments.playersWith(StaffTag.OWNER));
        assertEquals(List.of(), assignments.playersWith(null));
    }

    @Test
    void namesAreMatchedCaseInsensitivelyButKeptAsWritten() {
        StaffTagAssignments assignments = new StaffTagAssignments();

        assertTrue(assignments.add("Steve", StaffTag.OWNER));
        assertTrue(assignments.has("steve", StaffTag.OWNER));
        assertTrue(assignments.tagsOf("STEVE").contains(StaffTag.OWNER));
        assertFalse(assignments.add("steve", StaffTag.OWNER)); // same player

        assertEquals(List.of("Steve"), assignments.playersWith(StaffTag.OWNER));
        assertEquals(List.of("Steve"), assignments.allPlayers());
        assertEquals(List.of("Steve"), new ArrayList<>(assignments.toSectionMap().keySet()));
    }

    @Test
    void playerCanHoldMultipleTagsAndRemovingOneKeepsTheOther() {
        StaffTagAssignments assignments = new StaffTagAssignments();
        assignments.add("Steve", StaffTag.OWNER);
        assignments.add("Steve", StaffTag.TIER_TESTER);

        assertEquals(List.of(StaffTag.OWNER, StaffTag.TIER_TESTER), tags(assignments, "Steve"));

        assertTrue(assignments.remove("Steve", StaffTag.OWNER));
        assertFalse(assignments.has("Steve", StaffTag.OWNER));
        assertTrue(assignments.has("Steve", StaffTag.TIER_TESTER));
        assertEquals(List.of(StaffTag.TIER_TESTER), tags(assignments, "Steve"));
        assertEquals(List.of("Steve"), assignments.allPlayers());
    }

    @Test
    void removingTheLastTagDropsThePlayerEntirely() {
        StaffTagAssignments assignments = new StaffTagAssignments();
        assignments.add("Steve", StaffTag.OWNER);
        assertFalse(assignments.isEmpty());

        assertTrue(assignments.remove("Steve", StaffTag.OWNER));
        assertTrue(assignments.isEmpty());
        assertEquals(List.of(), assignments.allPlayers());
        assertTrue(assignments.tagsOf("Steve").isEmpty());
        assertEquals(Map.of(), assignments.toSectionMap());
        assertEquals(List.of(), assignments.playersWith(StaffTag.OWNER));
    }

    @Test
    void toSectionMapGivesFreshIndependentListsPerPlayer() {
        StaffTagAssignments empty = new StaffTagAssignments();
        assertEquals(Map.of(), empty.toSectionMap());

        StaffTagAssignments assignments = new StaffTagAssignments();
        assignments.add("Steve", StaffTag.OWNER);
        assignments.add("Dave", StaffTag.STAFF);

        LinkedHashMap<String, List<String>> map = assignments.toSectionMap();
        List<String> steve = map.get("Steve");
        List<String> dave = map.get("Dave");
        assertEquals(List.of("owner"), steve);
        assertEquals(List.of("staff"), dave);
        assertNotSame(steve, dave);

        // mutating one player's list must not touch the other's
        steve.add("admin");
        assertEquals(List.of("staff"), dave);

        // and a fresh save is unaffected by earlier mutations
        assertEquals(List.of("owner"), assignments.toSectionMap().get("Steve"));
        assertNotSame(steve, assignments.toSectionMap().get("Steve"));
    }

    @Test
    void loadAcceptsIdListsAndSingleIdStrings() {
        Map<Object, Object> section = new LinkedHashMap<>();
        section.put("Steve", List.of("owner", "admin"));
        section.put("Dave", "staff");

        StaffTagAssignments.LoadResult result = StaffTagAssignments.load(section);

        assertTrue(result.warnings().isEmpty());
        assertEquals(List.of(StaffTag.OWNER, StaffTag.ADMIN),
                tags(result.assignments(), "Steve"));
        assertEquals(List.of(StaffTag.STAFF), tags(result.assignments(), "Dave"));
        assertEquals(List.of("Steve", "Dave"), result.assignments().allPlayers());
    }

    @Test
    void loadMergesCaseInsensitiveDuplicateNamesIntoOnePlayer() {
        Map<Object, Object> section = new LinkedHashMap<>();
        section.put("Steve", List.of("owner"));
        section.put("steve", List.of("admin"));

        StaffTagAssignments.LoadResult result = StaffTagAssignments.load(section);

        assertTrue(result.warnings().isEmpty());
        // one player, both tags, first spelling kept
        assertEquals(List.of("Steve"), result.assignments().allPlayers());
        assertEquals(List.of(StaffTag.OWNER, StaffTag.ADMIN),
                tags(result.assignments(), "Steve"));
        assertEquals(1, result.assignments().toSectionMap().size());
        assertEquals(List.of("owner", "admin"), result.assignments().toSectionMap().get("Steve"));
    }

    @Test
    void loadSkipsUnknownTagsAndOddEntriesWithWarnings() {
        Map<Object, Object> section = new LinkedHashMap<>();
        section.put("Steve", List.of("owner", "mod"));     // unknown tag id
        section.put("Dave", List.of("staff", 42));          // non-text list entry
        section.put("   ", List.of("owner"));               // blank player name
        section.put("Eve", 42);                             // not a list or string
        section.put(7, List.of("owner"));                   // non-text player name
        section.put("Mallory", List.of("admin"));           // fine

        StaffTagAssignments.LoadResult result = StaffTagAssignments.load(section);

        // unknown tag, non-text entry, blank name, non-list value, non-text name
        assertEquals(5, result.warnings().size());
        assertTrue(result.warnings().stream().anyMatch(w -> w.contains("unknown tag 'mod'")));

        StaffTagAssignments assignments = result.assignments();
        assertEquals(List.of(StaffTag.OWNER), tags(assignments, "Steve")); // mod skipped
        assertEquals(List.of(StaffTag.STAFF), tags(assignments, "Dave"));  // 42 skipped
        assertEquals(List.of(StaffTag.ADMIN), tags(assignments, "Mallory"));
        assertFalse(assignments.has("Eve", StaffTag.OWNER));
        assertTrue(assignments.tagsOf("Eve").isEmpty());
        assertEquals(List.of("Steve", "Dave", "Mallory"), assignments.allPlayers());
    }

    @Test
    void loadNullOrEmptySectionGivesEmptyResultWithoutWarnings() {
        StaffTagAssignments.LoadResult fromNull = StaffTagAssignments.load(null);
        assertTrue(fromNull.warnings().isEmpty());
        assertTrue(fromNull.assignments().isEmpty());
        assertEquals(Map.of(), fromNull.assignments().toSectionMap());

        StaffTagAssignments.LoadResult fromEmpty = StaffTagAssignments.load(Map.of());
        assertTrue(fromEmpty.warnings().isEmpty());
        assertTrue(fromEmpty.assignments().isEmpty());
    }
}
