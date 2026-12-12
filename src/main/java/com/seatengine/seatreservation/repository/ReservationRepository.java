package com.seatengine.seatreservation.repository;

import com.seatengine.seatreservation.api.dto.CreateReservationRequest;
import com.seatengine.seatreservation.api.dto.ReservationResponse;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ReservationRepository {
    private final JdbcClient jdbcClient;

    public ReservationRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public Optional<ReservationResponse> insertHeld(CreateReservationRequest req, Duration holdDuration, String idempotencyKey) {
        return jdbcClient.sql("""
                        INSERT INTO reservations (
                            trip_id, route_id, train_id, seat_id,
                            start_stop, end_stop, passenger_name, status, expires_at, idempotency_key
                        )
                        SELECT
                            t.id, t.route_id, t.train_id, :seatId,
                            :startStop, :endStop, :passengerName, 'HELD', NOW() + (:holdSeconds * INTERVAL '1 second'), :idempotencyKey
                        FROM trips t
                        WHERE t.id = :tripId
                        ON CONFLICT (idempotency_key) WHERE idempotency_key IS NOT NULL DO NOTHING
                        RETURNING id, trip_id, seat_id, start_stop, end_stop,
                                  passenger_name, status, expires_at, created_at
                        """)
                .param("tripId", req.tripId())
                .param("seatId", req.seatId())
                .param("startStop", req.startStop())
                .param("endStop", req.endStop())
                .param("passengerName", req.passengerName().trim())
                .param("holdSeconds", holdDuration.toSeconds())
                .param("idempotencyKey", idempotencyKey)
                .query(ReservationResponse.class)
                .optional();
    }

    public Optional<ReservationResponse> findById(UUID id) {
        return jdbcClient.sql("""
                        SELECT id, trip_id, seat_id, start_stop, end_stop,
                               passenger_name, status, expires_at, created_at
                        FROM reservations
                        WHERE id = :id
                        """)
                .param("id", id)
                .query(ReservationResponse.class)
                .optional();
    }

    public Optional<ReservationResponse> cancel(UUID id) {
        return jdbcClient.sql("""
                        UPDATE reservations
                        SET status = 'CANCELLED', expires_at = NULL
                        WHERE id = :id
                          AND (status = 'CONFIRMED' OR (status = 'HELD' AND expires_at > NOW()))
                        RETURNING id, trip_id, seat_id, start_stop, end_stop,
                                  passenger_name, status, expires_at, created_at
                        """)
                .param("id", id)
                .query(ReservationResponse.class)
                .optional();
    }

    public Optional<ReservationResponse> confirmReservation(UUID id) {
        return jdbcClient.sql("""
                        UPDATE reservations
                        SET status = 'CONFIRMED', expires_at = NULL
                        WHERE id = :id
                          AND status = 'HELD'
                          AND expires_at > NOW()
                        RETURNING id, trip_id, seat_id, start_stop, end_stop,
                                  passenger_name, status, expires_at, created_at
                        """)
                .param("id", id)
                .query(ReservationResponse.class)
                .optional();
    }

    public int expireOverdueHolds() {
        return jdbcClient.sql("""
                        UPDATE reservations
                        SET status = 'EXPIRED'
                        WHERE status = 'HELD'
                          AND expires_at <= NOW()
                        """)
                .update();
    }

    public Optional<ReservationResponse> findByIdempotencyKey(String idempotencyKey) {
        return jdbcClient.sql("""
                            SELECT id, trip_id, seat_id, start_stop, end_stop,
                                passenger_name, status, expires_at, created_at
                                        FROM reservations
                                        WHERE idempotency_key = :idempotencyKey
                                        AND idempotency_key IS NOT NULL
                """)
                .param("idempotencyKey",idempotencyKey)
                .query(ReservationResponse.class)
                .optional();
    }


}
