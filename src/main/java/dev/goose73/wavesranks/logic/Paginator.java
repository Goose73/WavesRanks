package dev.goose73.wavesranks.logic;

import java.util.ArrayList;
import java.util.List;

/** Splits the tier rows into GUI pages of 5 rows (pure helper). */
public final class Paginator {

    /** Rows shown per page: 5 content rows in a 6-row chest. */
    public static final int PAGE_SIZE = 5;

    private Paginator() {
    }

    /** Number of pages needed for the rows (at least 1, even when empty). */
    public static int pageCount(int totalRows) {
        int rows = Math.max(0, totalRows);
        return Math.max(1, (rows + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    /** Clamps a page number into the valid 1..pageCount range. */
    public static int clamp(int page, int totalRows) {
        return Math.min(Math.max(1, page), pageCount(totalRows));
    }

    /** The rows for a page (clamped); the last page may be partial. */
    public static <T> List<T> slice(List<T> rows, int page) {
        int clamped = clamp(page, rows.size());
        int from = (clamped - 1) * PAGE_SIZE;
        if (from >= rows.size()) {
            return List.of();
        }
        int to = Math.min(from + PAGE_SIZE, rows.size());
        return new ArrayList<>(rows.subList(from, to));
    }
}
