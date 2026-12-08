CREATE TABLE stations (
                          id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                          code VARCHAR(10) NOT NULL UNIQUE,
                          name TEXT        NOT NULL
);

CREATE TABLE routes (
                        id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                        code VARCHAR(20) NOT NULL UNIQUE,
                        name TEXT        NOT NULL
);

CREATE TABLE route_stops (
                             route_id             BIGINT NOT NULL REFERENCES routes(id) ON DELETE CASCADE,
                             stop_order           INT    NOT NULL CHECK (stop_order >= 1),
                             station_id           BIGINT NOT NULL REFERENCES stations(id),
                             arrival_offset_min   INT    NOT NULL CHECK (arrival_offset_min >= 0),
                             departure_offset_min INT    NOT NULL CHECK (departure_offset_min >= arrival_offset_min),

                             PRIMARY KEY (route_id, stop_order),
                             UNIQUE (route_id, station_id)
);

CREATE TABLE trains (
                        id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                        code VARCHAR(30) NOT NULL UNIQUE,
                        name TEXT        NOT NULL
);

CREATE TABLE seats (
                       id           BIGINT      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                       train_id     BIGINT      NOT NULL REFERENCES trains(id) ON DELETE CASCADE,
                       coach_number INT         NOT NULL CHECK (coach_number >= 1),
                       seat_number  VARCHAR(10) NOT NULL,
                       seat_class   VARCHAR(20) NOT NULL DEFAULT 'SECOND'
                           CHECK (seat_class IN ('FIRST', 'SECOND')),

                       UNIQUE (train_id, coach_number, seat_number),
                       UNIQUE (id, train_id)
);

CREATE TABLE trips (
                       id             BIGINT      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                       route_id       BIGINT      NOT NULL REFERENCES routes(id),
                       train_id       BIGINT      NOT NULL REFERENCES trains(id),
                       departure_time TIMESTAMPTZ NOT NULL,

                       UNIQUE (train_id, departure_time),
                       UNIQUE (id, route_id, train_id)
);

CREATE TABLE reservations (
                              id             UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
                              trip_id        BIGINT      NOT NULL,
                              route_id       BIGINT      NOT NULL,
                              train_id       BIGINT      NOT NULL,
                              seat_id        BIGINT      NOT NULL,
                              start_stop     INT         NOT NULL,
                              end_stop       INT         NOT NULL,
                              passenger_name TEXT        NOT NULL CHECK (length(trim(passenger_name)) > 0),
                              status         VARCHAR(20) NOT NULL
                                  CHECK (status IN ('HELD', 'CONFIRMED', 'EXPIRED', 'CANCELLED')),
                              expires_at     TIMESTAMPTZ,
                              created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),

                              CONSTRAINT chk_valid_segment
                                  CHECK (start_stop < end_stop),
                              CONSTRAINT chk_held_requires_expiry
                                  CHECK (status <> 'HELD' OR expires_at IS NOT NULL),
                              CONSTRAINT fk_reservations_trip
                                  FOREIGN KEY (trip_id, route_id, train_id)
                                      REFERENCES trips (id, route_id, train_id),
                              CONSTRAINT fk_reservations_seat
                                  FOREIGN KEY (seat_id, train_id)
                                      REFERENCES seats (id, train_id),
                              CONSTRAINT fk_reservations_start_stop
                                  FOREIGN KEY (route_id, start_stop)
                                      REFERENCES route_stops (route_id, stop_order),
                              CONSTRAINT fk_reservations_end_stop
                                  FOREIGN KEY (route_id, end_stop)
                                      REFERENCES route_stops (route_id, stop_order)
);

CREATE INDEX idx_trips_route_departure
    ON trips (route_id, departure_time);

CREATE INDEX idx_route_stops_station
    ON route_stops (station_id, route_id);

CREATE INDEX idx_reservations_held_expires
    ON reservations (expires_at)
    WHERE status = 'HELD';