package com.fromdevtodev.northside.db.limits;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class QueryLimitsTest {

    @Test
    void pageSizeIsClamped() {
        assertEquals(QueryLimits.DEFAULT_PAGE_SIZE, QueryLimits.pageSize(null));
        assertEquals(QueryLimits.DEFAULT_PAGE_SIZE, QueryLimits.pageSize(0));
        assertEquals(5, QueryLimits.pageSize(5));
        assertEquals(QueryLimits.MAX_PAGE_SIZE, QueryLimits.pageSize(1_000_000));
    }

    @Test
    void offsetIsNeverNegative() {
        assertEquals(0, QueryLimits.offset(null));
        assertEquals(0, QueryLimits.offset(-3));
        assertEquals(40, QueryLimits.offset(40));
    }

    @Test
    void rangeMustBeOrderedAndShort() {
        Instant from = Instant.parse("2026-03-01T00:00:00Z");
        QueryLimits.checkRange(from, from.plusSeconds(7 * 86_400));
        assertThrows(IllegalArgumentException.class, () -> QueryLimits.checkRange(from, from));
        assertThrows(IllegalArgumentException.class, () -> QueryLimits.checkRange(from.plusSeconds(10), from));
        assertThrows(IllegalArgumentException.class,
                () -> QueryLimits.checkRange(from, from.plusSeconds(32L * 86_400)));
    }
}
