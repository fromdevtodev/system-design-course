-- The invariant: for any provider and time, at most one ACTIVE booking.
-- A partial unique index enforces uniqueness only among rows that satisfy the predicate,
-- so a cancelled booking does not block the slot (PostgreSQL docs, "Partial Indexes").
CREATE UNIQUE INDEX one_active_booking
  ON bookings (provider_id, starts_at)
  WHERE status = 'active';

-- A violating INSERT fails with SQLSTATE 23505 (unique_violation).
-- The application should map it to a normal outcome: "slot just taken", HTTP 409.
