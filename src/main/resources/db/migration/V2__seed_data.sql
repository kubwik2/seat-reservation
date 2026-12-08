
INSERT INTO stations (code, name) VALUES
                                      ('KRK', 'Kraków Główny'),
                                      ('KLC', 'Kielce Główne'),
                                      ('RDM', 'Radom Główny'),
                                      ('WAW', 'Warszawa Centralna'),
                                      ('GDN', 'Gdańsk Główny'),
                                      ('KTW', 'Katowice'),
                                      ('OPO', 'Opole Główne'),
                                      ('WRO', 'Wrocław Główny');

INSERT INTO routes (code, name) VALUES
                                    ('KRK-GDN', 'Kraków – Gdańsk InterCity'),
                                    ('KRK-WRO', 'Kraków – Wrocław Express');

INSERT INTO route_stops (route_id, stop_order, station_id, arrival_offset_min, departure_offset_min)
SELECT r.id, v.stop_order, s.id, v.arr, v.dep
FROM (VALUES
          ('KRK-GDN', 1, 'KRK',   0,   0),
          ('KRK-GDN', 2, 'KLC',  95, 100),
          ('KRK-GDN', 3, 'RDM', 150, 155),
          ('KRK-GDN', 4, 'WAW', 220, 230),
          ('KRK-GDN', 5, 'GDN', 395, 395),
          ('KRK-WRO', 1, 'KRK',   0,   0),
          ('KRK-WRO', 2, 'KTW',  55,  60),
          ('KRK-WRO', 3, 'OPO', 125, 130),
          ('KRK-WRO', 4, 'WRO', 185, 185)
     ) AS v(route_code, stop_order, station_code, arr, dep)
         JOIN routes   r ON r.code = v.route_code
         JOIN stations s ON s.code = v.station_code;

INSERT INTO trains (code, name) VALUES
                                    ('ED250-01', 'Pendolino ED250 #01'),
                                    ('ED161-04', 'Pesa Dart ED161 #04');

INSERT INTO seats (train_id, coach_number, seat_number, seat_class)
SELECT t.id, 1, gs::TEXT, 'FIRST'
FROM trains t
         CROSS JOIN generate_series(1, 8) AS gs
WHERE t.code = 'ED250-01'
UNION ALL
SELECT t.id, 2, gs::TEXT, 'SECOND'
FROM trains t
         CROSS JOIN generate_series(1, 12) AS gs
WHERE t.code = 'ED250-01'
UNION ALL
SELECT t.id, 1, gs::TEXT, 'SECOND'
FROM trains t
         CROSS JOIN generate_series(1, 12) AS gs
WHERE t.code = 'ED161-04';

INSERT INTO trips (route_id, train_id, departure_time)
SELECT r.id, t.id, v.departure_time
FROM (VALUES
          ('KRK-GDN', 'ED250-01', ((CURRENT_DATE + 1) + TIME '07:30') AT TIME ZONE 'Europe/Warsaw'),
          ('KRK-GDN', 'ED250-01', ((CURRENT_DATE + 2) + TIME '07:30') AT TIME ZONE 'Europe/Warsaw'),
          ('KRK-WRO', 'ED161-04', ((CURRENT_DATE + 1) + TIME '09:15') AT TIME ZONE 'Europe/Warsaw')
     ) AS v(route_code, train_code, departure_time)
         JOIN routes r ON r.code = v.route_code
         JOIN trains t ON t.code = v.train_code;

WITH target_trip AS (
    SELECT t.id AS trip_id, t.route_id, t.train_id
    FROM trips t
             JOIN routes r ON r.id = t.route_id
    WHERE r.code = 'KRK-GDN'
    ORDER BY t.departure_time
    LIMIT 1
    )
INSERT INTO reservations (
    trip_id, route_id, train_id, seat_id,
    start_stop, end_stop, passenger_name, status, expires_at
)
SELECT
    tt.trip_id, tt.route_id, tt.train_id, s.id,
    v.start_stop, v.end_stop, v.passenger_name, v.status, v.expires_at
FROM target_trip tt
         CROSS JOIN (VALUES
                         (1, '1', 1, 3, 'Anna Kowalska',    'CONFIRMED', NULL::TIMESTAMPTZ),
                         (1, '1', 3, 5, 'Jan Nowak',        'CONFIRMED', NULL::TIMESTAMPTZ),
                         (1, '2', 2, 4, 'Maria Zielińska',  'HELD',      NOW() + INTERVAL '15 minutes'),
                         (2, '1', 1, 5, 'Piotr Wiśniewski', 'CANCELLED', NULL::TIMESTAMPTZ),
                         (2, '2', 1, 4, 'Katarzyna Wójcik', 'EXPIRED',   NOW() - INTERVAL '30 minutes')
) AS v(coach_number, seat_number, start_stop, end_stop, passenger_name, status, expires_at)
         JOIN seats s
              ON s.train_id     = tt.train_id
                  AND s.coach_number = v.coach_number
                  AND s.seat_number  = v.seat_number;