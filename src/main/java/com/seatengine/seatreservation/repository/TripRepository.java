package com.seatengine.seatreservation.repository;

import com.seatengine.seatreservation.api.dto.AvailableSeatResponse;
import com.seatengine.seatreservation.api.dto.TripSummaryResponse;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class TripRepository {
    private final JdbcClient jdbcClient;

    public TripRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<TripSummaryResponse> findTrips(String fromCode, String toCode) {
        return jdbcClient.sql("""
                        SELECT
                            t.id                                                                   AS trip_id,
                            r.code                                                                 AS route_code,
                            r.name                                                                 AS route_name,
                            tr.code                                                                AS train_code,
                            rs_from.stop_order                                                     AS from_stop,
                            rs_to.stop_order                                                       AS to_stop,
                            t.departure_time + make_interval(mins => rs_from.departure_offset_min) AS departs_at,
                            t.departure_time + make_interval(mins => rs_to.arrival_offset_min)     AS arrives_at
                        FROM trips t
                                 JOIN routes      r       ON r.id = t.route_id
                                 JOIN trains      tr      ON tr.id = t.train_id
                                 JOIN route_stops rs_from ON rs_from.route_id = t.route_id
                                 JOIN stations    s_from  ON s_from.id = rs_from.station_id
                                 JOIN route_stops rs_to   ON rs_to.route_id = t.route_id
                                 JOIN stations    s_to    ON s_to.id = rs_to.station_id
                        WHERE s_from.code = :fromCode
                          AND s_to.code   = :toCode
                          AND rs_from.stop_order < rs_to.stop_order
                        ORDER BY departs_at"""
                )
                .param("fromCode", fromCode.trim().toUpperCase())
                .param("toCode", toCode.trim().toUpperCase())
                .query(TripSummaryResponse.class)
                .list();
    }

    public boolean existsTripById(long tripId) {
        Boolean result = jdbcClient.sql("""
                SELECT exists(
                Select 1 from trips
                         where id = :tripId)"""
        ).param("tripId",tripId).query(boolean.class).single();
        return result.equals(Boolean.TRUE);
    }

    public boolean routeHasStops(long tripId, int fromStop, int toStop) {
        Boolean result = jdbcClient.sql(
                """
                SELECT count(*)=2
                from route_stops rs join public.trips t on rs.route_id = t.route_id
                WHERE t.id = :tripId AND rs.stop_order IN (:fromStop,:toStop)
                """
                )
                .param("tripId", tripId)
                .param("fromStop", fromStop)
                .param("toStop", toStop)
                .query(boolean.class).single();
        return result.equals(Boolean.TRUE);
    }
    public List<AvailableSeatResponse> findAvailableSeats(long tripId, int fromStop, int toStop) {
        return jdbcClient.sql("""
                SELECT s.id AS seat_id, s.coach_number, s.seat_number, s.seat_class
                from trips t
                         join seats s on t.train_id = s.train_id
                WHERE t.id = :tripId
                  AND NOT EXISTS(Select 1
                                 FROM reservations res
                                 WHERE res.trip_id = t.id
                                   AND res.seat_id = s.id
                                   AND res.status IN ('HELD', 'CONFIRMED')
                                   AND res.start_stop < :toStop
                                   AND res.end_stop > :fromStop)
                ORDER BY s.coach_number, length(s.seat_number), s.seat_number
                """)
                .param("tripId",tripId)
                .param("fromStop",fromStop)
                .param("toStop",toStop)
                .query(AvailableSeatResponse.class)
                .list();
    }
}
