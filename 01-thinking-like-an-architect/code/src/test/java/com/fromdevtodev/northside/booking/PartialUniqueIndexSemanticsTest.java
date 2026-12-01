package com.fromdevtodev.northside.booking;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;

import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What the partial unique index does, and does not, forbid. Single request at a time, real PostgreSQL. */
class PartialUniqueIndexSemanticsTest extends PostgresIntegrationTest {

    @Autowired
    BookingService service;

    @BeforeEach
    void withTheIndex() {
        createSchema(Design.UNIQUE_INDEX);
    }

    @Test
    void aSecondActiveBookingForTheSameSlotIsRefused() {
        service.book(new BookingRequest(1, 1, TEN_O_CLOCK));

        assertThatThrownBy(() -> service.book(new BookingRequest(1, 2, TEN_O_CLOCK)))
                .isInstanceOf(SlotAlreadyBookedException.class);
        assertThat(activeBookings()).isEqualTo(1);
    }

    @Test
    void thePostgresErrorIsUniqueViolation23505() {
        service.book(new BookingRequest(1, 1, TEN_O_CLOCK));

        // Skip the check step and write directly, so we see the raw database reaction.
        assertThatThrownBy(() -> jdbc.sql("""
                        INSERT INTO bookings (provider_id, patient_id, starts_at, status)
                        VALUES (1, 2, :startsAt, 'active')
                        """)
                .param("startsAt", OffsetDateTime.ofInstant(TEN_O_CLOCK, ZoneOffset.UTC))
                .update())
                .isInstanceOf(DuplicateKeyException.class)
                .satisfies(e -> assertThat(((SQLException) ((DuplicateKeyException) e).getMostSpecificCause()).getSQLState())
                        .isEqualTo("23505"));
    }

    @Test
    void aCancelledBookingDoesNotBlockTheSlot() {
        Booking first = service.book(new BookingRequest(1, 1, TEN_O_CLOCK));
        service.cancel(first.id());

        service.book(new BookingRequest(1, 2, TEN_O_CLOCK)); // must succeed

        assertThat(activeBookings()).isEqualTo(1);
    }

    @Test
    void manyCancelledBookingsForTheSameSlotAreAllowed() {
        for (int patient = 1; patient <= 3; patient++) {
            jdbc.sql("""
                            INSERT INTO bookings (provider_id, patient_id, starts_at, status)
                            VALUES (1, :patient, '2030-01-01T10:00:00Z', 'cancelled')
                            """)
                    .param("patient", patient)
                    .update();
        }

        long total = jdbc.sql("SELECT count(*) FROM bookings").query(Long.class).single();
        assertThat(total).isEqualTo(3);
        assertThat(activeBookings()).isZero();
    }

    @Test
    void theAuditQueryIsEmpty() {
        service.book(new BookingRequest(1, 1, TEN_O_CLOCK));

        assertThat(auditInvariant()).isEmpty();
    }
}
