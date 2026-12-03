package com.fromdevtodev.northside.db.booking;

/** Raised when the UNIQUE constraint on booking.slot_id refuses a second booking (pattern P3). */
public class SlotTakenException extends RuntimeException {
    public SlotTakenException(long slotId) {
        super("slot " + slotId + " is already booked");
    }
}
