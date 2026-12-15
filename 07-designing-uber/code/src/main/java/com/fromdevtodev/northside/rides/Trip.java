package com.fromdevtodev.northside.rides;

import java.time.Instant;

/** A trip: a story with exactly one state at a time, and at most one driver. */
public final class Trip {

    public enum Outcome { NOTHING_TO_DO, REASSIGN, RECONCILE_LATER }

    private final String id;
    private TripState state = TripState.REQUESTED;
    private String driverId;

    public Trip(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public TripState state() {
        return state;
    }

    public String driverId() {
        return driverId;
    }

    /** Offer to a candidate, and keep the driver only if the atomic claim succeeds. */
    public boolean offerAndAccept(String candidate, DriverClaims claims) {
        state = state.moveTo(TripState.OFFERED);
        if (!claims.claim(candidate, id)) {
            return false;                       // somebody else won: go to the next candidate
        }
        driverId = candidate;
        state = state.moveTo(TripState.ACCEPTED);
        return true;
    }

    public void driverArrives() {
        state = state.moveTo(TripState.ARRIVING);
    }

    public void start() {
        state = state.moveTo(TripState.IN_PROGRESS);
    }

    public void complete(DriverClaims claims) {
        state = state.moveTo(TripState.COMPLETED);
        claims.release(driverId, id);
    }

    /**
     * The failure case: the driver accepted and then went silent.
     * Before the trip starts we expire the assignment, release the driver and search again.
     * Once the trip is in progress a lost connection is not a lost trip: we keep it and reconcile later.
     */
    public Outcome onHeartbeat(HeartbeatMonitor monitor, DriverClaims claims, Instant now) {
        if (driverId == null || !monitor.isLost(driverId, now)) {
            return Outcome.NOTHING_TO_DO;
        }
        if (state == TripState.IN_PROGRESS) {
            return Outcome.RECONCILE_LATER;
        }
        if (state == TripState.ACCEPTED || state == TripState.ARRIVING) {
            claims.release(driverId, id);
            driverId = null;
            state = state.moveTo(TripState.REQUESTED);
            return Outcome.REASSIGN;
        }
        return Outcome.NOTHING_TO_DO;
    }
}
