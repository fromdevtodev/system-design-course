-- Audit the invariant: "for any provider and time, at most one ACTIVE booking".
-- Returns one row per violation. With the partial unique index in place this is always empty.
-- For rules the database cannot enforce by itself, run a query like this on a schedule and alert on any row.
SELECT provider_id, starts_at, count(*) AS active_bookings
  FROM bookings
 WHERE status = 'active'
 GROUP BY provider_id, starts_at
HAVING count(*) > 1;
