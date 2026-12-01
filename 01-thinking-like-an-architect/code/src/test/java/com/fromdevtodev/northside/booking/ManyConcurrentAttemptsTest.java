package com.fromdevtodev.northside.booking;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static com.fromdevtodev.northside.booking.ManyConcurrentAttemptsTest.Outcome.BOOKED;
import static com.fromdevtodev.northside.booking.ManyConcurrentAttemptsTest.Outcome.REJECTED;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The test that tries to BREAK the rule: N requests for the same slot, all released at the same moment.
 *
 * <ul>
 *   <li>naive design (no constraint): more than one booking succeeds, and the audit query finds the violation;</li>
 *   <li>design with the partial unique index: exactly one succeeds, the rest are rejected, the audit is empty.</li>
 * </ul>
 */
class ManyConcurrentAttemptsTest extends PostgresIntegrationTest {

    private static final int N = 30;

    enum Outcome { BOOKED, REJECTED }

    @Autowired
    BookingService service;

    // ---- the video's scenario: Alex and Sam ------------------------------------------------------

    @Test
    void alexAndSamBothGetTheSlotInTheNaiveDesign() throws Exception {
        createSchema(Design.NAIVE);

        List<Outcome> results = runInParallel(2, this::bookTheSlot);

        assertThat(count(results, BOOKED)).isEqualTo(2);
        assertThat(activeBookings()).isEqualTo(2);
    }

    @Test
    void samIsRefusedWithTheUniqueIndex() throws Exception {
        createSchema(Design.UNIQUE_INDEX);

        List<Outcome> results = runInParallel(2, this::bookTheSlot);

        assertThat(count(results, BOOKED)).isEqualTo(1);
        assertThat(count(results, REJECTED)).isEqualTo(1);
        assertThat(activeBookings()).isEqualTo(1);
    }

    // ---- the test from the video: a few dozen requests -------------------------------------------

    @Test
    void naiveDesignBreaksTheRule() throws Exception {
        createSchema(Design.NAIVE);

        List<Outcome> results = runInParallel(N, this::bookTheSlot);

        assertThat(count(results, BOOKED)).as("the naive design should double book").isGreaterThan(1);
        assertThat(auditInvariant()).as("the audit query must find the violation").hasSize(1);
    }

    @Test
    void uniqueIndexKeepsExactlyOne() throws Exception {
        createSchema(Design.UNIQUE_INDEX);

        List<Outcome> results = runInParallel(N, this::bookTheSlot);

        assertThat(count(results, BOOKED)).isEqualTo(1);
        assertThat(count(results, REJECTED)).isEqualTo(N - 1);
        assertThat(auditInvariant()).as("the audit query must be empty").isEmpty();
    }

    // ---- helpers ---------------------------------------------------------------------------------

    /**
     * One request: check, wait at the barrier until every request has checked, then write.
     * The barrier is what lines the requests up inside the gap between the check and the write.
     */
    private Outcome bookTheSlot(int patientId, CyclicBarrier everyoneHasChecked) {
        try {
            service.bookWithPause(new BookingRequest(1, patientId, TEN_O_CLOCK), () -> await(everyoneHasChecked));
            return BOOKED;
        } catch (SlotAlreadyBookedException e) {
            return REJECTED;
        }
    }

    private interface Request {
        Outcome run(int patientId, CyclicBarrier barrier);
    }

    private List<Outcome> runInParallel(int requests, Request request) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(requests);
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        try {
            List<Callable<Outcome>> tasks = new ArrayList<>();
            for (int patientId = 1; patientId <= requests; patientId++) {
                int patient = patientId;
                tasks.add(() -> request.run(patient, barrier));
            }
            List<Outcome> results = new ArrayList<>();
            for (Future<Outcome> future : pool.invokeAll(tasks)) {
                results.add(get(future));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private static Outcome get(Future<Outcome> future) throws InterruptedException {
        try {
            return future.get(30, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException e) {
            throw new AssertionError("A request failed unexpectedly", e);
        }
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await(20, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("The requests never lined up at the barrier", e);
        }
    }

    private static long count(List<Outcome> results, Outcome outcome) {
        return results.stream().filter(r -> r == outcome).count();
    }
}
