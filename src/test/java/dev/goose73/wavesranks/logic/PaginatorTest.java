package dev.goose73.wavesranks.logic;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PaginatorTest {

    @Test
    void pageCountMatchesTheFiveRowLayout() {
        assertEquals(1, Paginator.pageCount(0));
        assertEquals(1, Paginator.pageCount(1));
        assertEquals(1, Paginator.pageCount(5));
        assertEquals(2, Paginator.pageCount(6));
        assertEquals(3, Paginator.pageCount(12)); // the default tier list (12 tiers)
    }

    @Test
    void clampKeepsPagesInRange() {
        assertEquals(1, Paginator.clamp(0, 13));
        assertEquals(1, Paginator.clamp(-5, 13));
        assertEquals(2, Paginator.clamp(2, 13));
        assertEquals(3, Paginator.clamp(99, 13));
        assertEquals(1, Paginator.clamp(5, 0));
    }

    @Test
    void sliceSplitsRowsAndClampsThePage() {
        List<Integer> rows = IntStream.rangeClosed(1, 13).boxed().toList();

        assertEquals(List.of(1, 2, 3, 4, 5), Paginator.slice(rows, 1));
        assertEquals(List.of(6, 7, 8, 9, 10), Paginator.slice(rows, 2));
        assertEquals(List.of(11, 12, 13), Paginator.slice(rows, 3));
    }

    @Test
    void lastPageIsPartialAndOutOfRangePagesAreClamped() {
        List<Integer> rows = IntStream.rangeClosed(1, 13).boxed().toList();

        assertEquals(3, Paginator.slice(rows, 3).size());
        assertEquals(List.of(11, 12, 13), Paginator.slice(rows, 4)); // clamped to last
        assertEquals(List.of(1, 2, 3, 4, 5), Paginator.slice(rows, -2)); // clamped to first
    }

    @Test
    void exactMultiplesHaveNoEmptyTrailingPage() {
        List<Integer> rows = IntStream.rangeClosed(1, 10).boxed().toList();

        assertEquals(2, Paginator.pageCount(rows.size()));
        assertEquals(5, Paginator.slice(rows, 2).size());
        assertEquals(List.of(6, 7, 8, 9, 10), Paginator.slice(rows, 2));
    }

    @Test
    void emptyListGivesOneEmptyPage() {
        assertEquals(1, Paginator.pageCount(0));
        assertEquals(List.of(), Paginator.slice(List.of(), 1));
    }
}
