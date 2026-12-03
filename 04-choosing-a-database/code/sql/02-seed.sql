-- Synthetic data. Every size is illustrative: about 2 million bookings, as in the episode.
-- 50 000 patients, 200 doctors, 2 million slots, 2 million bookings (one per slot).
INSERT INTO patient (name) SELECT 'Patient ' || g FROM generate_series(1, 50000) g;
INSERT INTO doctor  (name) SELECT 'Dr. ' || g      FROM generate_series(1, 200)   g;

-- 10 000 slots per doctor, 30 minutes apart, starting 2026-01-01.
INSERT INTO slot (doctor_id, starts_at)
SELECT d.id, timestamptz '2026-01-01 08:00+00' + (s * interval '30 minutes')
FROM doctor d CROSS JOIN generate_series(0, 9999) s;

-- One booking per slot, patients spread pseudo-randomly, a handful of common reasons and one rare one.
INSERT INTO booking (patient_id, slot_id, reason, created_at)
SELECT 1 + (random() * 49999)::int,
       sl.id,
       -- about 1 in 1 000 bookings is a rare reason: the new feature will search for it.
       CASE WHEN random() < 0.001 THEN 'second-opinion'
            ELSE (ARRAY['checkup','vaccination','cough','allergy','follow-up'])[1 + (random() * 4)::int]
       END,
       sl.starts_at - interval '7 days' + (random() * interval '5 days')
FROM slot sl;

ANALYZE;  -- refresh the planner statistics so the plans are realistic
