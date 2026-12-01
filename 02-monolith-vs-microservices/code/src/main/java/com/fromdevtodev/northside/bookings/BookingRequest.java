package com.fromdevtodev.northside.bookings;

import java.time.LocalDateTime;

public record BookingRequest(long patientId, LocalDateTime slot) {}
