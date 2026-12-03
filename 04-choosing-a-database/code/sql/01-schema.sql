-- Northside Clinic: normalized schema. Access patterns first:
--   P1  bookings of a patient, newest first
--   P2  bookings of a doctor in a date range
--   P3  create a booking without ever double-booking a slot
CREATE TABLE patient (
    id   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name text NOT NULL
);

CREATE TABLE doctor (
    id   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name text NOT NULL
);

CREATE TABLE slot (
    id        bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    doctor_id bigint      NOT NULL REFERENCES doctor (id),
    starts_at timestamptz NOT NULL
);

CREATE TABLE booking (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    patient_id bigint      NOT NULL REFERENCES patient (id),
    slot_id    bigint      NOT NULL REFERENCES slot (id),
    reason     text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    -- P3: the database itself refuses a second booking for the same slot.
    CONSTRAINT booking_slot_unique UNIQUE (slot_id)
);
-- Note: PRIMARY KEY and UNIQUE create indexes. Nothing else is indexed yet:
-- there is NO index for P1 (patient_id) and none for P2 (doctor_id and starts_at).
-- (Foreign keys do not create an index on the referencing column in PostgreSQL.)
