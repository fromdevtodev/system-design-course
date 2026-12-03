-- Before any index. EXPLAIN ANALYZE really executes the query: these two are SELECTs, so it is safe.
\echo '--- P1: bookings of one patient, newest first (no index on patient_id)'
EXPLAIN (ANALYZE, BUFFERS)
SELECT b.id, b.slot_id, b.reason, b.created_at
FROM booking b
WHERE b.patient_id = 12345
ORDER BY b.created_at DESC
LIMIT 20;

\echo '--- P2: bookings of one doctor in a date range (no index on slot for doctor and date)'
EXPLAIN (ANALYZE, BUFFERS)
SELECT b.id, s.starts_at, b.reason
FROM slot s JOIN booking b ON b.slot_id = s.id
WHERE s.doctor_id = 7
  AND s.starts_at >= timestamptz '2026-03-01 00:00+00'
  AND s.starts_at <  timestamptz '2026-03-08 00:00+00'
ORDER BY s.starts_at;
-- Look for "Seq Scan" nodes in both plans and write down each "Execution Time".
