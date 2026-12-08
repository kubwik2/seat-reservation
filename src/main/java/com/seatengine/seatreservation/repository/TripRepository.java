package com.seatengine.seatreservation.repository;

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
    public List<TripSummaryResponse> findTrips(String fromCode,String toCode){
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
                .param("fromCode",fromCode.trim().toUpperCase())
                .param("toCode",toCode.trim().toUpperCase())
                .query(TripSummaryResponse.class)
                .list();
    }
}
