package com.seatengine.seatreservation;

import com.seatengine.seatreservation.api.dto.CreateReservationRequest;
import com.seatengine.seatreservation.api.dto.ReservationResponse;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class ReservationConcurrencyTest extends AbstractIntegrationTest {

    @Test
    void hundredVirtualThreadsBookingOverlappingSegments_onlyOneSucceeds() throws Exception {
        long tripId = 1L;
        long seatId = findFreeSeatId(tripId);
        int threads = 100;

        var client = restClient();
        var ready = new CountDownLatch(threads);
        var start = new CountDownLatch(1);
        List<Future<ApiResult<ReservationResponse>>> futures = new ArrayList<>();

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < threads; i++) {
                int passenger = i;
                int from = (i % 2 == 0) ? 1 : 2;
                int to = (i % 2 == 0) ? 3 : 4;

                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return postReservation(
                            client,
                            new CreateReservationRequest(tripId, seatId, from, to, "Passenger " + passenger),
                            null
                    );
                }));
            }

            ready.await();
            start.countDown();

            List<Integer> statuses = new ArrayList<>();
            for (var future : futures) {
                statuses.add(future.get().status());
            }

            assertThat(statuses.stream().filter(s -> s == 201).count()).isEqualTo(1);
            assertThat(statuses.stream().filter(s -> s == 409).count()).isEqualTo(threads - 1);
        }

        Integer activeRows = jdbcClient.sql("""
                SELECT COUNT(*)
                FROM reservations
                WHERE trip_id = :tripId
                  AND seat_id = :seatId
                  AND status IN ('HELD', 'CONFIRMED')
                """)
                .param("tripId", tripId)
                .param("seatId", seatId)
                .query(Integer.class)
                .single();

        assertThat(activeRows).isEqualTo(1);
    }

    @Test
    void concurrentDuplicateRequestsWithSameIdempotencyKey_allReturnSameReservation() throws Exception {
        long tripId = 1L;
        long seatId = findFreeSeatId(tripId);
        int threads = 20;
        String key = "race-" + UUID.randomUUID();
        var request = new CreateReservationRequest(tripId, seatId, 1, 4, "Concurrent User");

        var client = restClient();
        var ready = new CountDownLatch(threads);
        var start = new CountDownLatch(1);
        List<Future<ApiResult<ReservationResponse>>> futures = new ArrayList<>();

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return postReservation(client, request, key);
                }));
            }

            ready.await();
            start.countDown();

            List<ApiResult<ReservationResponse>> results = new ArrayList<>();
            for (var future : futures) {
                results.add(future.get());
            }

            assertThat(results.stream().filter(r -> r.status() == 201).count()).isEqualTo(1);
            assertThat(results.stream().filter(r -> r.status() == 200).count()).isEqualTo(threads - 1);

            Set<UUID> uniqueIds = results.stream()
                    .map(r -> r.body().id())
                    .collect(Collectors.toSet());
            assertThat(uniqueIds).hasSize(1);
        }
    }
}