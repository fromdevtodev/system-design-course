package com.fromdevtodev.northside.rides;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class DriverClaimsTest {

    /** Two passengers claim driver 42 at the same moment. Returns how many believe they got the driver. */
    private static int race(DriverClaims claims, boolean naive, int passengers) throws Exception {
        claims.register("driver-42");
        ExecutorService pool = Executors.newFixedThreadPool(passengers);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger winners = new AtomicInteger();
        java.util.List<Future<?>> done = new java.util.ArrayList<>();
        for (int i = 0; i < passengers; i++) {
            String trip = "trip-" + i;
            done.add(pool.submit(() -> {
                go.await();
                boolean won = naive ? claims.claimNaively("driver-42", trip) : claims.claim("driver-42", trip);
                if (won) {
                    winners.incrementAndGet();
                }
                return null;
            }));
        }
        go.countDown();
        for (Future<?> f : done) {
            f.get(10, TimeUnit.SECONDS);
        }
        pool.shutdown();
        return winners.get();
    }

    @Test
    void naiveCheckThenChangePromisesTheDriverTwice() throws Exception {
        DriverClaims claims = new DriverClaims(() -> {
            try {
                Thread.sleep(100);                // the gap between the read and the write
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        assertTrue(race(claims, true, 2) >= 2, "both passengers should have passed the check");
    }

    @Test
    void atomicClaimHasExactlyOneWinner() throws Exception {
        for (int round = 0; round < 20; round++) {
            DriverClaims claims = new DriverClaims();
            assertEquals(1, race(claims, false, 50));
            assertEquals(DriverClaims.State.RESERVED, claims.stateOf("driver-42"));
        }
    }

    @Test
    void aDriverCanBeReleasedOnlyByTheTripThatHoldsIt() {
        DriverClaims claims = new DriverClaims();
        claims.register("d");
        assertTrue(claims.claim("d", "trip-1"));
        assertFalse(claims.claim("d", "trip-2"));
        assertFalse(claims.release("d", "trip-2"));
        assertTrue(claims.release("d", "trip-1"));
        assertTrue(claims.claim("d", "trip-2"));
    }
}
