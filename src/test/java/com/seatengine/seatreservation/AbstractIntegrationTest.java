package com.seatengine.seatreservation;

import com.seatengine.seatreservation.api.dto.CreateReservationRequest;
import com.seatengine.seatreservation.api.dto.ReservationResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.scheduling.enabled=false"
)
abstract class AbstractIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    static {
        POSTGRES.start();
    }

    @LocalServerPort
    protected int port;

    @Autowired
    protected JdbcClient jdbcClient;

    protected record ApiResult<T>(int status, T body) {}

    protected RestClient restClient() {
        return RestClient.create("http://localhost:" + port);
    }

    protected ApiResult<ReservationResponse> postReservation(
            RestClient client,
            CreateReservationRequest request,
            String idempotencyKey
    ) {
        var spec = client.post()
                .uri("/api/reservations")
                .contentType(MediaType.APPLICATION_JSON);

        if (idempotencyKey != null) {
            spec = spec.header("Idempotency-Key", idempotencyKey);
        }

        return spec.body(request)
                .exchange((req, res) -> {
                    int code = res.getStatusCode().value();
                    ReservationResponse body = res.getStatusCode().is2xxSuccessful()
                            ? res.bodyTo(ReservationResponse.class)
                            : null;
                    return new ApiResult<>(code, body);
                });
    }

    protected long findFreeSeatId(long tripId) {
        return jdbcClient.sql("""
                SELECT s.id
                FROM trips t
                JOIN seats s ON s.train_id = t.train_id
                WHERE t.id = :tripId
                  AND NOT EXISTS (
                      SELECT 1
                      FROM reservations r
                      WHERE r.trip_id = t.id
                        AND r.seat_id = s.id
                        AND r.status IN ('HELD', 'CONFIRMED')
                  )
                ORDER BY s.id
                LIMIT 1
                """)
                .param("tripId", tripId)
                .query(Long.class)
                .single();
    }
}