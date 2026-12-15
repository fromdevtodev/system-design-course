package com.fromdevtodev.northside.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Random;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class BackoffTest {

    private static final Duration BASE = Duration.ofMillis(500);
    private static final Duration CAP = Duration.ofSeconds(30);

    @Test
    void waitingGrowsAndStopsAtTheCap() {
        assertEquals(500L, Backoff.exponential(0, BASE, CAP).toMillis());
        assertEquals(1000L, Backoff.exponential(1, BASE, CAP).toMillis());
        assertEquals(4000L, Backoff.exponential(3, BASE, CAP).toMillis());
        assertEquals(30_000L, Backoff.exponential(20, BASE, CAP).toMillis());
    }

    @Test
    void jitterStaysBetweenZeroAndTheExponentialValue() {
        Random random = new Random(1);
        for (int attempt = 0; attempt < 10; attempt++) {
            long top = Backoff.exponential(attempt, BASE, CAP).toMillis();
            for (int i = 0; i < 200; i++) {
                long w = Backoff.fullJitter(attempt, BASE, CAP, random).toMillis();
                assertTrue(w >= 0 && w <= top, "wait " + w + " outside 0.." + top);
            }
        }
    }

    @Test
    void jitterSpreadsPhonesThatFailedTogether() {
        Random random = new Random(2);
        long distinct = IntStream.range(0, 1000)
                .mapToLong(i -> Backoff.fullJitter(5, BASE, CAP, random).toMillis())
                .distinct().count();
        assertTrue(distinct > 500, "1000 phones should not retry at only " + distinct + " different moments");
    }
}
