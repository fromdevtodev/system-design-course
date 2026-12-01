package com.fromdevtodev.northside.booking;

import java.time.Instant;

/** A saved booking. A booking is never deleted: its status is {@code active} or {@code cancelled}. */
public record Booking(long id, int providerId, int patientId, Instant startsAt, String status) {
}
