\echo '--- P1 again, now with booking_patient_created_idx'
EXPLAIN (ANALYZE, BUFFERS)
SELECT b.id, b.slot_id, b.reason, b.created_at
FROM booking b
WHERE b.patient_id = 12345
ORDER BY b.created_at DESC
LIMIT 20;
\echo '--- P2 again, now with slot_doctor_starts_idx'
EXPLAIN (ANALYZE, BUFFERS)
SELECT b.id, s.starts_at, b.reason
FROM slot s JOIN booking b ON b.slot_id = s.id
WHERE s.doctor_id = 7
  AND s.starts_at >= timestamptz '2026-03-01 00:00+00'
  AND s.starts_at <  timestamptz '2026-03-08 00:00+00'
ORDER BY s.starts_at;

-- Expected shape: "Index Scan using booking_patient_created_idx" for P1 and an index scan on slot_doctor_starts_idx for P2, far fewer buffers, far lower time.
-- Exact numbers depend on your machine and the random data: compare the two runs, do not quote them.

\echo '--- Safe way to test a write: EXPLAIN ANALYZE executes it, so roll it back'
BEGIN;
EXPLAIN (ANALYZE) UPDATE booking SET reason = 'checkup' WHERE patient_id = 12345;
ROLLBACK;
