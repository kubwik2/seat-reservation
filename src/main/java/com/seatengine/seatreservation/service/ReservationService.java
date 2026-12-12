package com.seatengine.seatreservation.service;

import com.seatengine.seatreservation.api.dto.CreateReservationRequest;
import com.seatengine.seatreservation.api.dto.CreateReservationResult;
import com.seatengine.seatreservation.api.dto.ReservationResponse;
import com.seatengine.seatreservation.repository.ReservationRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class ReservationService {

    private final ReservationRepository reservationRepository;
    @Value("${spring.app.reservation.hold-duration}")
    Duration holdDuration;

    public ReservationService(ReservationRepository reservationRepository) {
        this.reservationRepository = reservationRepository;
    }

    public CreateReservationResult createReservation(CreateReservationRequest req, String rawIdempotencyKey) {
        if (req.startStop() >= req.endStop()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "startStop must be less than endStop");
        }
        String idempotencyKey = normalizeIdempotencyKey(rawIdempotencyKey);

        try {
            Optional<ReservationResponse> inserted = reservationRepository.insertHeld(req, holdDuration, idempotencyKey);
            if (inserted.isPresent()) {
                return new CreateReservationResult(inserted.get(), true);
            }
        } catch (DataIntegrityViolationException ex) {
            if (idempotencyKey != null) {
                Optional<ReservationResponse> existing = reservationRepository.findByIdempotencyKey(idempotencyKey);
                if (existing.isPresent()) {
                    return replayOrRejectMismatch(existing.get(), req);
                }
            }
            throw ex;
        }
        if (idempotencyKey != null) {
            Optional<ReservationResponse> existing = reservationRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                return replayOrRejectMismatch(existing.get(), req);
            }
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found: " + req.tripId());

    }

    public ReservationResponse getById(UUID id) {
        return reservationRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reservation not found: " + id));
    }

    @Transactional
    public ReservationResponse cancelReservation(UUID id) {
        return reservationRepository.cancel(id).orElseGet(() -> {
            ReservationResponse existing = getById(id);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Reservation cannot be cancelled in status: " + existing.status());
        });
    }

    @Transactional
    public ReservationResponse confirmReservation(UUID id) {
        return reservationRepository.confirmReservation(id).orElseGet(() -> {
            ReservationResponse existing = getById(id);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Reservation cannot be confirmed in status: " + existing.status());
        });
    }

    private String normalizeIdempotencyKey(String rawKey) {
        if (rawKey == null) {
            return null;
        }
        String normalizedKey = rawKey.trim();
        if (normalizedKey.isEmpty() || normalizedKey.length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key must be between 1 and 128 characters");
        }
        return normalizedKey;
    }

    private CreateReservationResult replayOrRejectMismatch(ReservationResponse existing, CreateReservationRequest request) {
        boolean matches = Objects.equals(existing.tripId(), request.tripId()) && Objects.equals(existing.seatId(), request.seatId()) && Objects.equals(existing.startStop(), request.startStop()) && Objects.equals(existing.endStop(), request.endStop()) && Objects.equals(existing.passengerName(), request.passengerName());

        if (!matches) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Idempotency-Key was already used with different request parameters");
        }
        return new CreateReservationResult(existing, false);
    }
}
