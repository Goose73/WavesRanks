package dev.goose73.wavesranks.logic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StaffTagTest {

    @Test
    void tagsAreInDisplayPriorityOrder() {
        assertEquals(List.of(StaffTag.OWNER, StaffTag.ADMIN, StaffTag.STAFF, StaffTag.TIER_TESTER),
                List.of(StaffTag.values()));
        assertEquals(4, StaffTag.values().length);
    }

    @Test
    void labelsAndIdsMatchTheEnumNames() {
        assertEquals("OWNER", StaffTag.OWNER.label());
        assertEquals("ADMIN", StaffTag.ADMIN.label());
        assertEquals("STAFF", StaffTag.STAFF.label());
        assertEquals("TIER TESTER", StaffTag.TIER_TESTER.label());

        assertEquals("owner", StaffTag.OWNER.id());
        assertEquals("admin", StaffTag.ADMIN.id());
        assertEquals("staff", StaffTag.STAFF.id());
        assertEquals("tier_tester", StaffTag.TIER_TESTER.id());
    }

    @Test
    void defaultPrioritiesDescendAndSitAboveTheTierPriority() {
        int[] expected = {4000, 3000, 2000, 1500};
        StaffTag[] tags = StaffTag.values();
        for (int i = 0; i < tags.length; i++) {
            assertEquals(expected[i], tags[i].defaultPriority(), tags[i].name());
            // above the competitive tier prefix priority (1000)
            assertTrue(tags[i].defaultPriority() > 1000, tags[i].name());
        }
        for (int i = 1; i < tags.length; i++) {
            assertTrue(tags[i - 1].defaultPriority() > tags[i].defaultPriority(),
                    tags[i - 1].name() + " must outrank " + tags[i].name());
        }
        assertTrue(StaffTag.TIER_TESTER.defaultPriority() > 1000);
    }

    @Test
    void defaultGroupsMatchTheIds() {
        assertEquals("owner", StaffTag.OWNER.defaultGroup());
        assertEquals("admin", StaffTag.ADMIN.defaultGroup());
        assertEquals("staff", StaffTag.STAFF.defaultGroup());
        assertEquals("tier_tester", StaffTag.TIER_TESTER.defaultGroup());
    }

    @Test
    void defaultHexColoursArePresent() {
        for (StaffTag tag : StaffTag.values()) {
            assertFalse(tag.defaultHex().isBlank(), tag.name());
            assertTrue(tag.defaultHex().startsWith("#"), tag.name());
        }
    }

    @Test
    void parseAcceptsIdLabelAndNoUnderscoreForms() {
        assertEquals(StaffTag.OWNER, StaffTag.parse("owner").orElseThrow());
        assertEquals(StaffTag.OWNER, StaffTag.parse("OWNER").orElseThrow());
        assertEquals(StaffTag.OWNER, StaffTag.parse("Owner").orElseThrow());
        assertEquals(StaffTag.ADMIN, StaffTag.parse("admin").orElseThrow());
        assertEquals(StaffTag.STAFF, StaffTag.parse("staff").orElseThrow());
        assertEquals(StaffTag.TIER_TESTER, StaffTag.parse("tier_tester").orElseThrow());
        assertEquals(StaffTag.TIER_TESTER, StaffTag.parse("TIER TESTER").orElseThrow());
        assertEquals(StaffTag.TIER_TESTER, StaffTag.parse("tier tester").orElseThrow());
        assertEquals(StaffTag.TIER_TESTER, StaffTag.parse("tiertester").orElseThrow());
        assertEquals(StaffTag.TIER_TESTER, StaffTag.parse("Tier-Tester").orElseThrow());
    }

    @Test
    void parseRejectsInvalidInput() {
        assertTrue(StaffTag.parse("mod").isEmpty());
        assertTrue(StaffTag.parse("").isEmpty());
        assertTrue(StaffTag.parse("   ").isEmpty());
        assertTrue(StaffTag.parse("e").isEmpty());
        assertTrue(StaffTag.parse(null).isEmpty());
    }

    @Test
    void idsStringListsEveryIdInOrder() {
        assertEquals("owner, admin, staff, tier_tester", StaffTag.idsString());
    }
}
