package com.seatengine.seatreservation.api;

import com.seatengine.seatreservation.api.dto.CreateReservationRequest;
import com.seatengine.seatreservation.api.dto.CreateReservationResult;
import com.seatengine.seatreservation.api.dto.ReservationResponse;
import com.seatengine.seatreservation.service.ReservationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {
    private final ReservationService reservationService;

    public ReservationController(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationResponse createReservation(@Valid @RequestBody CreateReservationRequest request, @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        CreateReservationResult result = reservationService.createReservation(request, idempotencyKey);
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.reservation()).getBody();
    }

    @GetMapping("/{id}")
    public ReservationResponse getById(@PathVariable UUID id) {
        return reservationService.getById(id);
    }

    @DeleteMapping("/{id}")
    public ReservationResponse cancelReservationById(@PathVariable UUID id) {
        return reservationService.cancelReservation(id);
    }

    @PostMapping("/{id}/confirm")
    public ReservationResponse confirmReservationById(@PathVariable UUID id) {
        return reservationService.confirmReservation(id);
    }
}
