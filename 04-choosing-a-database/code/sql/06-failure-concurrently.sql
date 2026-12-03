-- THE FAILURE: a new feature searches bookings by reason, and production has no index on it.
\echo '--- 1. The slow query (Seq Scan on booking, every search reads the whole table)'
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, patient_id, created_at FROM booking WHERE reason = 'second-opinion';

-- Detection: log every statement slower than 500 ms (the threshold is our choice), then read the plan.
--   ALTER SYSTEM SET log_min_duration_statement = '500ms';
--   SELECT pg_reload_conf();

-- THE FIX: build the index without blocking inserts, updates or deletes.
-- It takes longer (two scans of the table), and it cannot run inside a transaction block.
\echo '--- 2. CREATE INDEX CONCURRENTLY (run it by itself, not inside BEGIN ... COMMIT)'
CREATE INDEX CONCURRENTLY booking_reason_idx ON booking (reason);

-- If it fails, it leaves an INVALID index behind. Check, drop and retry:
\echo '--- 3. Any invalid index?'
SELECT c.relname AS index_name, i.indisvalid
FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid
WHERE NOT i.indisvalid;
-- DROP INDEX CONCURRENTLY booking_reason_idx;   -- then run step 2 again

ANALYZE booking;
\echo '--- 4. The same query again'
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, patient_id, created_at FROM booking WHERE reason = 'second-opinion';
-- Honest note: the index pays off because 'second-opinion' is rare (about 1 in 1 000 rows).
-- For a common reason such as 'vaccination' (about 1 in 5) the planner may keep scanning the table,
-- and with a LIMIT the scan can even finish early. Read the plan, do not assume.
