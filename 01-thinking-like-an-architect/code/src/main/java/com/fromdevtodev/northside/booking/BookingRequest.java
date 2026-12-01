package com.fromdevtodev.northside.booking;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.Instant;

/** What a patient asks for: one provider, at one time, for one patient. */
public record BookingRequest(
        @Positive int providerId,
        @Positive int patientId,
        @NotNull Instant startsAt) {
}
