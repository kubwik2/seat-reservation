package com.seatengine.seatreservation.service;

import com.seatengine.seatreservation.api.dto.CreateReservationRequest;
import com.seatengine.seatreservation.api.dto.ReservationResponse;
import com.seatengine.seatreservation.repository.ReservationRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class ReservationService {

    private final ReservationRepository reservationRepository;

    public ReservationService(ReservationRepository reservationRepository) {
        this.reservationRepository = reservationRepository;
    }

    public ReservationResponse createReservation(CreateReservationRequest req) {
        if (req.startStop() >= req.endStop()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "startStop must be less than endStop"
            );
        }
        return reservationRepository.insertConfirmed(req)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Trip not found: " + req.tripId()
                ));
    }

    public ReservationResponse getById(UUID id) {
        return reservationRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Reservation not found: " + id
                ));
    }

    public ReservationResponse cancelReservation(UUID id) {
        return reservationRepository.cancel(id)
                .orElseGet(() -> {
                    ReservationResponse existing = getById(id);
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Reservation cannot be cancelled in status: " + existing.status()
                    );
                });
    }
}
