package com.fromdevtodev.northside.rides;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One driver, one active trip. Two ways to claim a driver, side by side:
 *
 * - claimNaively(): read the state, then write it. There is a gap between the two steps.
 * - claim(): check and change are ONE atomic operation (compare-and-set on the map entry).
 *   The return value tells the caller whether it won. This is the in-memory twin of
 *   UPDATE drivers SET state = 'RESERVED' ... WHERE id = :d AND state = 'FREE'.
 */
public final class DriverClaims {

    public enum State { FREE, RESERVED }

    private final Map<String, State> states = new ConcurrentHashMap<>();
    private final Map<String, String> tripOf = new ConcurrentHashMap<>();
    private final Runnable gap;

    /** @param gap code run between the read and the write of the naive claim (use it to widen the race in tests) */
    public DriverClaims(Runnable gap) {
        this.gap = gap;
    }

    public DriverClaims() {
        this(() -> { });
    }

    public void register(String driverId) {
        states.put(driverId, State.FREE);
        tripOf.remove(driverId);
    }

    /** Racy: check, then change. Both callers can pass the check. */
    public boolean claimNaively(String driverId, String tripId) {
        if (states.get(driverId) == State.FREE) {
            gap.run();
            states.put(driverId, State.RESERVED);
            tripOf.put(driverId, tripId);
            return true;
        }
        return false;
    }

    /** Atomic: only one caller can move FREE to RESERVED. */
    public boolean claim(String driverId, String tripId) {
        boolean won = states.replace(driverId, State.FREE, State.RESERVED);
        if (won) {
            tripOf.put(driverId, tripId);
        }
        return won;
    }

    /** Give the driver back (the assignment expired), but only if it is still held for that trip. */
    public boolean release(String driverId, String tripId) {
        if (tripId.equals(tripOf.get(driverId)) && tripOf.remove(driverId, tripId)) {
            states.put(driverId, State.FREE);
            return true;
        }
        return false;
    }

    public State stateOf(String driverId) {
        return states.get(driverId);
    }

    public String tripOf(String driverId) {
        return tripOf.get(driverId);
    }
}
