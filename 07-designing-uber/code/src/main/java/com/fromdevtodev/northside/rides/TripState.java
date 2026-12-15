package com.fromdevtodev.northside.rides;

import java.util.EnumSet;
import java.util.Set;

/** The state of a trip. At every moment a trip is in exactly one of these. */
public enum TripState {
    REQUESTED, OFFERED, ACCEPTED, ARRIVING, IN_PROGRESS, COMPLETED, CANCELLED, EXPIRED;

    private static final java.util.Map<TripState, Set<TripState>> ALLOWED = new java.util.EnumMap<>(TripState.class);

    static {
        ALLOWED.put(REQUESTED, EnumSet.of(OFFERED, CANCELLED, EXPIRED));
        ALLOWED.put(OFFERED, EnumSet.of(OFFERED, ACCEPTED, CANCELLED, EXPIRED));   // OFFERED -> OFFERED: next candidate
        ALLOWED.put(ACCEPTED, EnumSet.of(ARRIVING, REQUESTED, CANCELLED));          // REQUESTED here: the assignment expired, search again
        ALLOWED.put(ARRIVING, EnumSet.of(IN_PROGRESS, REQUESTED, CANCELLED));
        ALLOWED.put(IN_PROGRESS, EnumSet.of(COMPLETED));                            // a started trip is never reassigned
        ALLOWED.put(COMPLETED, EnumSet.noneOf(TripState.class));
        ALLOWED.put(CANCELLED, EnumSet.noneOf(TripState.class));
        ALLOWED.put(EXPIRED, EnumSet.noneOf(TripState.class));
    }

    public boolean canMoveTo(TripState next) {
        return ALLOWED.get(this).contains(next);
    }

    public TripState moveTo(TripState next) {
        if (!canMoveTo(next)) {
            throw new IllegalStateException("forbidden move " + this + " -> " + next);
        }
        return next;
    }
}
