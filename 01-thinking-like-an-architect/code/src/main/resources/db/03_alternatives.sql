-- Alternatives to the unique index. They need a materialized slot row to act on.
CREATE TABLE slots (
  id          bigserial   PRIMARY KEY,
  provider_id integer     NOT NULL,
  starts_at   timestamptz NOT NULL,
  booked_by   integer     NULL REFERENCES patients (id),
  UNIQUE (provider_id, starts_at)
);

-- (B) Conditional update: claim the slot only if it is still free, then check the row count.
--     The application must treat "0 rows updated" as "slot just taken".
UPDATE slots
   SET booked_by = :patient_id
 WHERE id = :slot_id
   AND booked_by IS NULL;

-- (C) Explicit row lock: the second transaction waits until the first one finishes.
BEGIN;
SELECT booked_by FROM slots WHERE id = :slot_id FOR UPDATE;
-- if booked_by IS NULL then: UPDATE slots SET booked_by = :patient_id WHERE id = :slot_id;
COMMIT;

-- (D) SERIALIZABLE: run the whole check-then-write in
--     BEGIN ISOLATION LEVEL SERIALIZABLE; ... COMMIT;
--     The database may abort one transaction (SQLSTATE 40001, serialization_failure);
--     the application MUST retry the whole transaction.
