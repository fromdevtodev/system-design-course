package com.fromdevtodev.northside.rides;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

class TripTest {

    private static final Instant T0 = Instant.parse("2026-12-05T20:00:00Z");

    private final DriverClaims claims = new DriverClaims();
    private final HeartbeatMonitor monitor = new HeartbeatMonitor(Duration.ofSeconds(15));

    private void drivers(String... ids) {
        for (String id : ids) {
            claims.register(id);
            monitor.beat(id, T0);
        }
    }

    @Test
    void forbiddenMovesAreRefused() {
        assertThrows(IllegalStateException.class, () -> TripState.IN_PROGRESS.moveTo(TripState.REQUESTED));
        assertThrows(IllegalStateException.class, () -> TripState.COMPLETED.moveTo(TripState.IN_PROGRESS));
        assertFalse(TripState.CANCELLED.canMoveTo(TripState.ACCEPTED));
        assertTrue(TripState.OFFERED.canMoveTo(TripState.ACCEPTED));
    }

    @Test
    void theLoserOfTheClaimGoesToTheNextCandidate() {
        drivers("d1", "d2");
        Trip a = new Trip("A");
        Trip b = new Trip("B");
        assertTrue(a.offerAndAccept("d1", claims));
        assertFalse(b.offerAndAccept("d1", claims));      // same driver: the atomic claim says no
        assertEquals(TripState.OFFERED, b.state());
        assertTrue(b.offerAndAccept("d2", claims));       // the next candidate
        assertEquals("d1", a.driverId());
        assertEquals("d2", b.driverId());
    }

    @Test
    void aSilentDriverAfterAcceptingIsReleasedAndTheTripSearchesAgain() {
        drivers("d1", "d2");
        Trip trip = new Trip("A");
        assertTrue(trip.offerAndAccept("d1", claims));

        // d1 stops sending heartbeats; d2 keeps beating
        Instant later = T0.plusSeconds(20);
        monitor.beat("d2", later);
        assertEquals(Trip.Outcome.REASSIGN, trip.onHeartbeat(monitor, claims, later));
        assertEquals(TripState.REQUESTED, trip.state());
        assertEquals(DriverClaims.State.FREE, claims.stateOf("d1"));

        assertTrue(trip.offerAndAccept("d2", claims));
        assertEquals("d2", trip.driverId());
    }

    @Test
    void aTripAlreadyInProgressIsKeptAndReconciledLater() {
        drivers("d1");
        Trip trip = new Trip("A");
        trip.offerAndAccept("d1", claims);
        trip.driverArrives();
        trip.start();
        Instant later = T0.plusSeconds(60);
        assertEquals(Trip.Outcome.RECONCILE_LATER, trip.onHeartbeat(monitor, claims, later));
        assertEquals(TripState.IN_PROGRESS, trip.state());
        assertEquals("d1", trip.driverId());
    }

    @Test
    void aHealthyDriverIsLeftAlone() {
        drivers("d1");
        Trip trip = new Trip("A");
        trip.offerAndAccept("d1", claims);
        assertEquals(Trip.Outcome.NOTHING_TO_DO, trip.onHeartbeat(monitor, claims, T0.plusSeconds(5)));
    }
}
