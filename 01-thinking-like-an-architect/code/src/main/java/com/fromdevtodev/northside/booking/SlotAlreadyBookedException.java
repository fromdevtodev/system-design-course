package com.fromdevtodev.northside.booking;

import java.time.Instant;

/**
 * The slot already has an active booking. This is an expected outcome, not a crash:
 * the web layer turns it into HTTP 409 Conflict.
 */
public class SlotAlreadyBookedException extends RuntimeException {

    public SlotAlreadyBookedException(int providerId, Instant startsAt) {
        super("Provider " + providerId + " already has an active booking at " + startsAt);
    }

    public SlotAlreadyBookedException(int providerId, Instant startsAt, Throwable cause) {
        super("Provider " + providerId + " already has an active booking at " + startsAt, cause);
    }
}
