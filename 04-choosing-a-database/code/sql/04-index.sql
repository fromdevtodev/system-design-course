-- P1: bookings of a patient, newest first. Column order matters: equality first, then the sort.
CREATE INDEX booking_patient_created_idx ON booking (patient_id, created_at DESC);

-- P2: bookings of a doctor in a date range. Equality column first, range column second.
-- A doctor cannot have two slots at the same moment, so it can also be UNIQUE.
CREATE UNIQUE INDEX slot_doctor_starts_idx ON slot (doctor_id, starts_at);

-- In production you would build it without blocking writes (see 06-failure-concurrently.sql):
--   CREATE INDEX CONCURRENTLY ...
ANALYZE booking;
ANALYZE slot;
