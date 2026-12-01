package com.fromdevtodev.northside.bookings;

import java.time.LocalDateTime;

public record Booking(long id, long patientId, LocalDateTime slot) {}
