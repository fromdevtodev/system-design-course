package com.fromdevtodev.northside.db.booking;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The three access patterns of the episode, one method each. */
@Repository
public class BookingRepository {

    private final JdbcClient jdbc;

    public BookingRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** P1: bookings of a patient, newest first. Served by (patient_id, created_at DESC). */
    public List<Booking> forPatient(long patientId, int limit, int offset) {
        return jdbc.sql("""
                SELECT id, patient_id, slot_id, reason, created_at
                FROM booking
                WHERE patient_id = :patientId
                ORDER BY created_at DESC
                LIMIT :limit OFFSET :offset
                """)
                .param("patientId", patientId)
                .param("limit", limit)
                .param("offset", offset)
                .query((rs, n) -> new Booking(rs.getLong("id"), rs.getLong("patient_id"),
                        rs.getLong("slot_id"), rs.getString("reason"),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    /** P2: bookings of a doctor in a date range. Served by (doctor_id, starts_at) on slot. */
    public List<Booking> forDoctor(long doctorId, Instant from, Instant to, int limit) {
        return jdbc.sql("""
                SELECT b.id, b.patient_id, b.slot_id, b.reason, b.created_at
                FROM slot s JOIN booking b ON b.slot_id = s.id
                WHERE s.doctor_id = :doctorId
                  AND s.starts_at >= :from AND s.starts_at < :to
                ORDER BY s.starts_at
                LIMIT :limit
                """)
                .param("doctorId", doctorId)
                .param("from", Timestamp.from(from))
                .param("to", Timestamp.from(to))
                .param("limit", limit)
                .query((rs, n) -> new Booking(rs.getLong("id"), rs.getLong("patient_id"),
                        rs.getLong("slot_id"), rs.getString("reason"),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    /**
     * P3: create a booking. We do not check "is the slot free?" first and then insert: two requests
     * could both pass the check. The UNIQUE constraint decides, atomically, inside the transaction.
     */
    @Transactional
    public long create(long patientId, long slotId, String reason) {
        try {
            return jdbc.sql("""
                    INSERT INTO booking (patient_id, slot_id, reason)
                    VALUES (:patientId, :slotId, :reason)
                    RETURNING id
                    """)
                    .param("patientId", patientId)
                    .param("slotId", slotId)
                    .param("reason", reason)
                    .query(Long.class)
                    .single();
        } catch (DuplicateKeyException e) {
            throw new SlotTakenException(slotId);
        }
    }
}
