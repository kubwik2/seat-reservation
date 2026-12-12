CREATE EXTENSION IF NOT EXISTS btree_gist;

ALTER TABLE reservations
    ADD COLUMN segment int4range
        GENERATED ALWAYS AS (int4range(start_stop, end_stop, '[)')) STORED;

ALTER TABLE reservations
    ADD CONSTRAINT no_overlapping_active_reservations
        EXCLUDE USING gist (
        trip_id WITH =,
        seat_id WITH =,
        segment WITH &&
        )
        WHERE (status IN ('HELD', 'CONFIRMED'));