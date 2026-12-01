package com.fromdevtodev.northside.booking;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/** Plain SQL access to the {@code bookings} table. No business rules live here. */
@Repository
class BookingRepository {

    private final JdbcClient jdbc;

    BookingRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The "check" step of check-then-write: is there already an active booking for this slot? */
    boolean hasActiveBooking(int providerId, Instant startsAt) {
        Long count = jdbc.sql("""
                        SELECT count(*)
                          FROM bookings
                         WHERE provider_id = :provider
                           AND starts_at   = :startsAt
                           AND status      = 'active'
                        """)
                .param("provider", providerId)
                .param("startsAt", utc(startsAt))
                .query(Long.class)
                .single();
        return count > 0;
    }

    /**
     * The "write" step. With the partial unique index in place, a second active booking for the same
     * provider and time makes PostgreSQL fail with SQLSTATE 23505, which Spring reports as
     * {@link org.springframework.dao.DuplicateKeyException}.
     */
    Booking insert(BookingRequest request) {
        Long id = jdbc.sql("""
                        INSERT INTO bookings (provider_id, patient_id, starts_at, status)
                        VALUES (:provider, :patient, :startsAt, 'active')
                        RETURNING id
                        """)
                .param("provider", request.providerId())
                .param("patient", request.patientId())
                .param("startsAt", utc(request.startsAt()))
                .query(Long.class)
                .single();
        return new Booking(id, request.providerId(), request.patientId(), request.startsAt(), "active");
    }

    /** Marks an active booking as cancelled. Returns the number of rows changed (0 or 1). */
    int cancel(long id) {
        return jdbc.sql("UPDATE bookings SET status = 'cancelled' WHERE id = :id AND status = 'active'")
                .param("id", id)
                .update();
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
