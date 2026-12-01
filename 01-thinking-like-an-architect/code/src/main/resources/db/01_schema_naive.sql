-- Northside Clinic — naive schema (PostgreSQL).
-- Correct for one request at a time. NOT safe under concurrency: nothing stops two active bookings.
CREATE TABLE providers (
  id   integer PRIMARY KEY,
  name text    NOT NULL
);

CREATE TABLE patients (
  id   integer PRIMARY KEY,
  name text    NOT NULL
);

CREATE TABLE bookings (
  id          bigserial   PRIMARY KEY,
  provider_id integer     NOT NULL REFERENCES providers (id),
  patient_id  integer     NOT NULL REFERENCES patients (id),
  starts_at   timestamptz NOT NULL,
  status      text        NOT NULL CHECK (status IN ('active', 'cancelled')),
  created_at  timestamptz NOT NULL DEFAULT now()
);
