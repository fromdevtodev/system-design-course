package com.fromdevtodev.northside.db.limits;

import java.time.Duration;
import java.time.Instant;

/**
 * Limits that protect the database from the next surprise: a row limit, a bounded date range
 * and an offset ceiling. Plain Java, so it is easy to test without a database.
 * The values are illustrative defaults, not recommendations.
 */
public final class QueryLimits {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;
    public static final Duration MAX_RANGE = Duration.ofDays(31);

    private QueryLimits() {
    }

    /** Returns a page size between 1 and MAX_PAGE_SIZE; null or non-positive means the default. */
    public static int pageSize(Integer requested) {
        if (requested == null || requested <= 0) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(requested, MAX_PAGE_SIZE);
    }

    /** Offset is never negative. */
    public static int offset(Integer requested) {
        return requested == null || requested < 0 ? 0 : requested;
    }

    /** Rejects ranges that are empty, reversed or longer than MAX_RANGE. */
    public static void checkRange(Instant from, Instant to) {
        if (from == null || to == null || !from.isBefore(to)) {
            throw new IllegalArgumentException("'from' must be before 'to'");
        }
        if (Duration.between(from, to).compareTo(MAX_RANGE) > 0) {
            throw new IllegalArgumentException("range is longer than " + MAX_RANGE.toDays() + " days");
        }
    }
}
