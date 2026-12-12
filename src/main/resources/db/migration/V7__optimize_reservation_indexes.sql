CREATE INDEX idx_reservations_active_trip_seat
    ON reservations (trip_id, seat_id)
    INCLUDE (segment)
    WHERE status IN ('HELD', 'CONFIRMED');