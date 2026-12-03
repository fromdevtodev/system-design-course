package com.fromdevtodev.northside.db.booking;

import java.time.Instant;

public record Booking(long id, long patientId, long slotId, String reason, Instant createdAt) {
}
