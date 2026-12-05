#!/usr/bin/env bash
# Two buyers, one item. First the naive "check, then change" (it oversells), then the conditional UPDATE.
#   docker compose up -d && ./sql/race.sh
# Override the connection with, for example:  PSQL="psql -h localhost -U market -d market" ./sql/race.sh
set -euo pipefail
PSQL=${PSQL:-"psql -h localhost -U market -d market"}
Q="$PSQL -v ON_ERROR_STOP=1 -q -t -A"

echo "== 1. naive: read the stock, then change it (a one second gap between the two steps) =="
$Q <<'SQL'
DROP TABLE IF EXISTS naive_sale; DROP TABLE IF EXISTS naive_item;
CREATE TABLE naive_item (id int PRIMARY KEY, stock int NOT NULL);   -- no CHECK on purpose: the invariant is only in the code
CREATE TABLE naive_sale (buyer text);
INSERT INTO naive_item VALUES (1, 1);
SQL
naive_buyer() {
  $Q <<SQL
DO \$\$
DECLARE s int;
BEGIN
  SELECT stock INTO s FROM naive_item WHERE id = 1;                  -- 1. check
  IF s > 0 THEN
    PERFORM pg_sleep(1);                                             --    the gap
    UPDATE naive_item SET stock = stock - 1 WHERE id = 1;            -- 2. change
    INSERT INTO naive_sale VALUES ('$1');
  END IF;
END \$\$;
SQL
}
naive_buyer A & naive_buyer B & wait
echo "stock = $($Q -c 'SELECT stock FROM naive_item')   sales = $($Q -c 'SELECT count(*) FROM naive_sale')   <- two sales for one item"

echo
echo "== 2. conditional UPDATE: the database decides =="
$Q <<'SQL'
DELETE FROM reservation;
DELETE FROM customer_order;
UPDATE product SET stock_available = 1 WHERE id = 1;
DROP TABLE IF EXISTS race_result;
CREATE TABLE race_result (buyer text, won boolean);
SQL
cond_buyer() {
  $Q <<SQL
DO \$\$
DECLARE n int; o bigint;
BEGIN
  INSERT INTO customer_order DEFAULT VALUES RETURNING id INTO o;
  PERFORM pg_sleep(1);                                               -- same delay, but now it is harmless
  UPDATE product SET stock_available = stock_available - 1
  WHERE id = 1 AND stock_available >= 1;                             -- check and change in one statement
  GET DIAGNOSTICS n = ROW_COUNT;
  IF n = 1 THEN
    INSERT INTO reservation (product_id, order_id, quantity, expires_at) VALUES (1, o, 1, now() + interval '10 minutes');
  END IF;
  INSERT INTO race_result VALUES ('$1', n = 1);
END \$\$;
SQL
}
cond_buyer A & cond_buyer B & wait
$Q -c "SELECT 'buyer ' || buyer || ' ' || CASE WHEN won THEN 'got the item' ELSE 'sold out' END FROM race_result ORDER BY won DESC"
echo "stock = $($Q -c 'SELECT stock_available FROM product WHERE id = 1')   reservations = $($Q -c 'SELECT count(*) FROM reservation')"
