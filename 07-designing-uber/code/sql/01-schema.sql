-- One driver, one active trip: the state lives next to the driver.
DROP TABLE IF EXISTS driver;
CREATE TABLE driver (
    id      text PRIMARY KEY,
    state   text NOT NULL DEFAULT 'FREE' CHECK (state IN ('FREE', 'RESERVED', 'BUSY')),
    trip_id text
);
INSERT INTO driver (id) VALUES ('driver-42');
