package com.fromdevtodev.northside.db.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Runs against a real PostgreSQL started by Testcontainers (needs Docker). It checks the behaviour
 * of the access patterns, in particular that the UNIQUE constraint refuses a double booking.
 * It does not measure speed: use the SQL scripts and EXPLAIN ANALYZE for that.
 */
@Testcontainers
@SpringBootTest
@TestPropertySource(properties = {
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=file:sql/01-schema.sql"
})
class BookingRepositoryIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    BookingRepository bookings;

    @Autowired
    JdbcClient jdbc;

    @Test
    void secondBookingForTheSameSlotIsRefused() {
        jdbc.sql("INSERT INTO patient (name) VALUES ('Alex Moreno')").update();
        jdbc.sql("INSERT INTO doctor (name) VALUES ('Dr. Ruiz')").update();
        jdbc.sql("INSERT INTO slot (doctor_id, starts_at) VALUES (1, '2026-12-07T09:00:00Z')").update();

        bookings.create(1, 1, "vaccination");
        assertThrows(SlotTakenException.class, () -> bookings.create(1, 1, "cough"));
    }

    @Test
    void patientBookingsComeNewestFirst() {
        jdbc.sql("INSERT INTO patient (name) VALUES ('Sam')").update();
        jdbc.sql("INSERT INTO doctor (name) VALUES ('Dr. Lee')").update();
        jdbc.sql("INSERT INTO slot (doctor_id, starts_at) VALUES (1, '2026-12-08T09:00:00Z'), (1, '2026-12-08T09:30:00Z')").update();
        long patient = jdbc.sql("SELECT max(id) FROM patient").query(Long.class).single();
        long slotA = jdbc.sql("SELECT max(id) - 1 FROM slot").query(Long.class).single();
        long slotB = slotA + 1;
        bookings.create(patient, slotA, "first");
        bookings.create(patient, slotB, "second");

        var list = bookings.forPatient(patient, 10, 0);
        assertEquals("second", list.get(0).reason());
    }

    @Test
    void doctorRangeReturnsOnlyTheRange() {
        Instant from = Instant.parse("2026-12-01T00:00:00Z");
        Instant to = Instant.parse("2026-12-02T00:00:00Z");
        assertEquals(0, bookings.forDoctor(9999, from, to, 10).size());
    }
}
