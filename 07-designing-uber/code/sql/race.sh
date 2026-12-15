#!/usr/bin/env bash
# Two passengers, one driver. First the naive "read the state, then write it", then the conditional UPDATE.
#   docker compose up -d && ./sql/race.sh
# Override the connection with, for example:  PSQL="psql -h localhost -U rides -d rides" ./sql/race.sh
set -euo pipefail
PSQL=${PSQL:-"psql -h localhost -U rides -d rides"}
Q="$PSQL -v ON_ERROR_STOP=1 -q -t -A"
here=$(cd "$(dirname "$0")" && pwd)

echo "== 1. naive: read the state, then write it (a one second gap between the two steps) =="
$Q -f "$here/01-schema.sql"
$Q -c "DROP TABLE IF EXISTS promise; CREATE TABLE promise (trip text, driver text);"
naive() {
  $Q <<SQL
DO \$\$
DECLARE s text;
BEGIN
  SELECT state INTO s FROM driver WHERE id = 'driver-42';                    -- 1. check
  IF s = 'FREE' THEN
    PERFORM pg_sleep(1);                                                     --    the gap
    UPDATE driver SET state = 'RESERVED', trip_id = '$1' WHERE id = 'driver-42';   -- 2. change
    INSERT INTO promise VALUES ('$1', 'driver-42');
  END IF;
END \$\$;
SQL
}
naive trip-A & naive trip-B & wait
echo "promises for driver-42: $($Q -c "SELECT count(*) FROM promise")   <- the same driver promised to two trips"

echo
echo "== 2. conditional UPDATE: the database decides =="
$Q -f "$here/01-schema.sql"
$Q -c "DROP TABLE IF EXISTS claim_result; CREATE TABLE claim_result (trip text, won boolean);"
atomic() {
  $Q <<SQL
DO \$\$
DECLARE n int;
BEGIN
  PERFORM pg_sleep(1);                                                       -- the same delay, now harmless
  UPDATE driver SET state = 'RESERVED', trip_id = '$1'
  WHERE id = 'driver-42' AND state = 'FREE';                                 -- check and change in one statement
  GET DIAGNOSTICS n = ROW_COUNT;
  INSERT INTO claim_result VALUES ('$1', n = 1);
END \$\$;
SQL
}
atomic trip-A & atomic trip-B & wait
$Q -c "SELECT trip || ' ' || CASE WHEN won THEN 'got the driver' ELSE 'lost: next candidate' END FROM claim_result ORDER BY won DESC"
echo "driver-42 is held by: $($Q -c "SELECT trip_id FROM driver WHERE id = 'driver-42'")"
