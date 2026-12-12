package com.seatengine.seatreservation;

import com.seatengine.seatreservation.api.dto.CreateReservationRequest;
import com.seatengine.seatreservation.api.dto.ReservationResponse;
import com.seatengine.seatreservation.service.ReservationExpirationJob;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

public class ReservationIntegrationTest extends AbstractIntegrationTest {
    @Autowired
    private ReservationExpirationJob expirationJob;

    @Test
    void adjacentSegmentsOnSameSeatBothSucceed() {
        long tripId = 1L;
        long seatId = findFreeSeatId(tripId);
        var client = restClient();

        var first = postReservation(client, new CreateReservationRequest(tripId, seatId, 1, 3, "Alice"), null);
        var second = postReservation(client, new CreateReservationRequest(tripId, seatId, 3, 5, "Bob"), null);

        assertThat(first.status()).isEqualTo(201);
        assertThat(second.status()).isEqualTo(201);
    }

    @Test
    void partialOverlapOnSameSeat_returnsConflict() {
        long tripId = 1L;
        long seatId = findFreeSeatId(tripId);
        var client = restClient();

        var first = postReservation(client, new CreateReservationRequest(tripId, seatId, 1, 3, "Alice"), null);
        var overlap = postReservation(client, new CreateReservationRequest(tripId, seatId, 2, 4, "Bob"), null);

        assertThat(first.status()).isEqualTo(201);
        assertThat(overlap.status()).isEqualTo(409);
    }
    @Test
    void cancellingReservation_freesSeatForRebooking() {
        long tripId = 1L;
        long seatId = findFreeSeatId(tripId);
        var client = restClient();

        var created = postReservation(client, new CreateReservationRequest(tripId, seatId, 1, 3, "Alice"), null);
        assertThat(created.status()).isEqualTo(201);

        int deleteStatus = client.delete()
                .uri("/api/reservations/{id}", created.body().id())
                .exchange((req, res) -> res.getStatusCode().value());
        assertThat(deleteStatus).isBetween(200, 204);

        var rebooked = postReservation(client, new CreateReservationRequest(tripId, seatId, 1, 3, "Bob"), null);
        assertThat(rebooked.status()).isEqualTo(201);
    }
    @Test
    void expiredHold_cannotBeConfirmedAndFreesSeatAfterExpirationJob() {
        long tripId = 1L;
        long seatId = findFreeSeatId(tripId);
        var client = restClient();

        var hold = postReservation(client, new CreateReservationRequest(tripId, seatId, 1, 3, "Alice"), null);
        assertThat(hold.status()).isEqualTo(201);
        assertThat(hold.body().status()).isEqualTo("HELD");

        jdbcClient.sql("UPDATE reservations SET expires_at = NOW() - INTERVAL '1 minute' WHERE id = :id")
                .param("id", hold.body().id())
                .update();

        int confirmStatus = client.post()
                .uri("/api/reservations/{id}/confirm", hold.body().id())
                .exchange((req, res) -> res.getStatusCode().value());
        assertThat(confirmStatus).isEqualTo(409);

        expirationJob.expireOverdueHolds();

        var fetched = client.get()
                .uri("/api/reservations/{id}", hold.body().id())
                .retrieve()
                .body(ReservationResponse.class);
        assertThat(fetched.status()).isEqualTo("EXPIRED");

        var rebooked = postReservation(client, new CreateReservationRequest(tripId, seatId, 1, 3, "Bob"), null);
        assertThat(rebooked.status()).isEqualTo(201);
    }
    @Test
    void idempotencyKey_replaysOriginalReservationAndRejectsMismatch() {
        long tripId = 1L;
        long seat1 = findFreeSeatId(tripId);
        var client = restClient();
        String key = "test-" + UUID.randomUUID();
        var request = new CreateReservationRequest(tripId, seat1, 1, 3, "Alice");

        var first = postReservation(client, request, key);
        var replay = postReservation(client, request, key);

        assertThat(first.status()).isEqualTo(201);
        assertThat(replay.status()).isEqualTo(200);
        assertThat(replay.body().id()).isEqualTo(first.body().id());

        long seat2 = findFreeSeatId(tripId);
        var mismatch = postReservation(client, new CreateReservationRequest(tripId, seat2, 1, 3, "Alice"), key);
        assertThat(mismatch.status()).isEqualTo(422);
    }
}

