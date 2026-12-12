-- =============================================================================
-- Seat Reservation Engine — PostgreSQL Benchmark Script (~351k synthetic rows)
--
-- Prerequisites:
--   1. Migrations V1..V7 applied on a clean local PostgreSQL instance.
--   2. Stop the Spring Boot app before running so ReservationExpirationJob
--      does not expire the 500 overdue holds prior to Test 2A.
--
-- Usage:
--   Run section by section in your SQL IDE, or execute via psql.
--   For Section 3, execute each EXPLAIN block twice and record the second run
--   (warm cache). Reset the local database afterward with `docker compose down -v`.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. SYNTHETIC DATASET SEED (idempotent — skipped if BENCH-T1 already exists)
--    Dataset breakdown on `reservations`:
--      - 250,000 CONFIRMED (50,000 with non-null idempotency_key)
--      -  50,000 EXPIRED   (historical, excluded from partial GiST / B-tree indexes)
--      -  50,000 CANCELLED (historical, excluded from partial GiST / B-tree indexes)
--      -   1,000 HELD      (500 overdue, 500 active)
-- -----------------------------------------------------------------------------
DO $$
    DECLARE
        v_route_id BIGINT;
        v_train_id BIGINT;
        v_s1 BIGINT; v_s2 BIGINT; v_s3 BIGINT; v_s4 BIGINT; v_s5 BIGINT;
    BEGIN
        IF EXISTS (SELECT 1 FROM trains WHERE code = 'BENCH-T1') THEN
            RAISE NOTICE 'Benchmark dataset (BENCH-T1) already exists; skipping seed.';
            RETURN;
        END IF;

        INSERT INTO stations (code, name) VALUES
                                              ('BST1', 'Bench Station 1'),
                                              ('BST2', 'Bench Station 2'),
                                              ('BST3', 'Bench Station 3'),
                                              ('BST4', 'Bench Station 4'),
                                              ('BST5', 'Bench Station 5');

        SELECT id INTO v_s1 FROM stations WHERE code = 'BST1';
        SELECT id INTO v_s2 FROM stations WHERE code = 'BST2';
        SELECT id INTO v_s3 FROM stations WHERE code = 'BST3';
        SELECT id INTO v_s4 FROM stations WHERE code = 'BST4';
        SELECT id INTO v_s5 FROM stations WHERE code = 'BST5';

        INSERT INTO routes (code, name)
        VALUES ('BENCH-R1', 'Benchmark Route')
        RETURNING id INTO v_route_id;

        INSERT INTO route_stops (route_id, stop_order, station_id, arrival_offset_min, departure_offset_min) VALUES
                                                                                                                 (v_route_id, 1, v_s1,   0,   0),
                                                                                                                 (v_route_id, 2, v_s2,  30,  32),
                                                                                                                 (v_route_id, 3, v_s3,  60,  62),
                                                                                                                 (v_route_id, 4, v_s4,  90,  92),
                                                                                                                 (v_route_id, 5, v_s5, 120, 120);

        INSERT INTO trains (code, name)
        VALUES ('BENCH-T1', 'Benchmark Train')
        RETURNING id INTO v_train_id;

        -- 4 coaches x 50 seats = 200 seats
        INSERT INTO seats (train_id, coach_number, seat_number, seat_class)
        SELECT v_train_id,
               c,
               s::TEXT,
               CASE WHEN c = 1 THEN 'FIRST' ELSE 'SECOND' END
        FROM generate_series(1, 4) AS c
                 CROSS JOIN generate_series(1, 50) AS s;

        -- 1,000 scheduled trips
        INSERT INTO trips (route_id, train_id, departure_time)
        SELECT v_route_id,
               v_train_id,
               TIMESTAMPTZ '2027-01-01 06:00:00+00' + (g * INTERVAL '6 hours')
        FROM generate_series(1, 1000) AS g;

        -- 250,000 CONFIRMED bookings across adjacent segments [1, 3) and [3, 5)
        -- (50,000 populated with idempotency keys)
        WITH bench_seats AS (
            SELECT id, ROW_NUMBER() OVER (ORDER BY id) AS rn
            FROM seats
            WHERE train_id = v_train_id
        )
        INSERT INTO reservations (
            trip_id, route_id, train_id, seat_id,
            start_stop, end_stop, passenger_name,
            status, expires_at, idempotency_key
        )
        SELECT t.id, t.route_id, t.train_id, bs.id,
               seg.start_stop, seg.end_stop, 'Bench Passenger',
               'CONFIRMED', NULL,
               CASE WHEN bs.rn <= 25 THEN 'bench-' || t.id || '-' || bs.id || '-' || seg.start_stop END
        FROM trips t
                 CROSS JOIN bench_seats bs
                 CROSS JOIN (VALUES (1, 3), (3, 5)) AS seg(start_stop, end_stop)
        WHERE t.train_id = v_train_id
          AND bs.rn <= 125;

        -- 100,000 historical bookings (50,000 EXPIRED + 50,000 CANCELLED)
        WITH bench_seats AS (
            SELECT id, ROW_NUMBER() OVER (ORDER BY id) AS rn
            FROM seats
            WHERE train_id = v_train_id
        )
        INSERT INTO reservations (
            trip_id, route_id, train_id, seat_id,
            start_stop, end_stop, passenger_name,
            status, expires_at
        )
        SELECT t.id, t.route_id, t.train_id, bs.id,
               h.start_stop, h.end_stop, 'History Passenger',
               h.status, h.expires_at
        FROM trips t
                 CROSS JOIN bench_seats bs
                 CROSS JOIN (VALUES
                                 (1, 3, 'EXPIRED',   NOW() - INTERVAL '2 days'),
                                 (2, 5, 'CANCELLED', NULL::TIMESTAMPTZ)
        ) AS h(start_stop, end_stop, status, expires_at)
        WHERE t.train_id = v_train_id
          AND bs.rn BETWEEN 126 AND 175;

        -- 1,000 HELD bookings (500 overdue, 500 active)
        WITH bench_trips AS (
            SELECT id, route_id, train_id, ROW_NUMBER() OVER (ORDER BY id) AS trn
            FROM trips
            WHERE train_id = v_train_id
        ),
             bench_seats AS (
                 SELECT id, ROW_NUMBER() OVER (ORDER BY id) AS srn
                 FROM seats
                 WHERE train_id = v_train_id
             )
        INSERT INTO reservations (
            trip_id, route_id, train_id, seat_id,
            start_stop, end_stop, passenger_name,
            status, expires_at
        )
        SELECT bt.id, bt.route_id, bt.train_id, bs.id,
               1, 4, 'Hold Passenger',
               'HELD',
               CASE WHEN bt.trn <= 50
                        THEN NOW() - INTERVAL '5 minutes'
                    ELSE NOW() + INTERVAL '10 minutes'
                   END
        FROM bench_trips bt
                 CROSS JOIN bench_seats bs
        WHERE bt.trn <= 100
          AND bs.srn BETWEEN 176 AND 185;
    END $$;

-- Refresh planner statistics and visibility map (must run outside a transaction)
VACUUM ANALYZE reservations;


-- -----------------------------------------------------------------------------
-- 2. DATASET & INDEX FOOTPRINT INSPECTION
--    On a clean database after V2 seed: bench_trip_id = 4, free_seat_id = 232.
-- -----------------------------------------------------------------------------
SELECT t.id AS bench_trip_id, s.id AS free_seat_id
FROM trips t
         JOIN trains tr ON tr.id = t.train_id
         JOIN seats s ON s.train_id = tr.id
WHERE tr.code = 'BENCH-T1'
  AND s.coach_number = 4
  AND s.seat_number = '50'
ORDER BY t.id
LIMIT 1;

SELECT status, COUNT(*) AS row_count
FROM reservations
GROUP BY status
ORDER BY row_count DESC;

SELECT c.relname AS object_name,
       CASE c.relkind WHEN 'r' THEN 'table' ELSE 'index' END AS kind,
       pg_size_pretty(pg_relation_size(c.oid)) AS size
FROM pg_class c
         LEFT JOIN pg_index i ON i.indexrelid = c.oid
WHERE c.relname = 'reservations'
   OR i.indrelid = 'reservations'::REGCLASS
ORDER BY pg_relation_size(c.oid) DESC;


-- -----------------------------------------------------------------------------
-- 3. QUERY BENCHMARKS — EXPLAIN (ANALYZE, BUFFERS)
--    Update trip_id (4) and seat_id (232) below if Section 2 returned different IDs.
-- -----------------------------------------------------------------------------

-- [TEST 1] findAvailableSeats — seat availability lookup for a single trip & segment
EXPLAIN (ANALYZE, BUFFERS)
SELECT s.id, s.coach_number, s.seat_number, s.seat_class
FROM trips t
         JOIN seats s ON s.train_id = t.train_id
WHERE t.id = 4
  AND NOT EXISTS (
    SELECT 1
    FROM reservations r
    WHERE r.trip_id = t.id
      AND r.seat_id = s.id
      AND r.status IN ('HELD', 'CONFIRMED')
      AND r.segment && int4range(1, 4, '[)')
)
ORDER BY s.coach_number, s.seat_number;

-- [TEST 2A] expireOverdueHolds — active batch (500 overdue HELD rows)
BEGIN;
EXPLAIN (ANALYZE, BUFFERS)
UPDATE reservations
SET status = 'EXPIRED'
WHERE status = 'HELD'
  AND expires_at <= NOW();
ROLLBACK;

-- [TEST 2B] expireOverdueHolds — idle scheduler cycle (0 overdue HELD rows)
BEGIN;
EXPLAIN (ANALYZE, BUFFERS)
UPDATE reservations
SET status = 'EXPIRED'
WHERE status = 'HELD'
  AND expires_at <= NOW() - INTERVAL '1 hour';
ROLLBACK;

-- [TEST 3] insertHeld — new HELD booking (GiST exclusion check + 4x FK + ON CONFLICT)
BEGIN;
EXPLAIN (ANALYZE, BUFFERS)
INSERT INTO reservations (
    trip_id, route_id, train_id, seat_id,
    start_stop, end_stop, passenger_name,
    status, expires_at, idempotency_key
)
SELECT t.id, t.route_id, t.train_id, 232,
       1, 4, 'Benchmark Passenger',
       'HELD', NOW() + INTERVAL '10 minutes', 'bench-live-key-1'
FROM trips t
WHERE t.id = 4
ON CONFLICT (idempotency_key) WHERE idempotency_key IS NOT NULL DO NOTHING
RETURNING id;
ROLLBACK;