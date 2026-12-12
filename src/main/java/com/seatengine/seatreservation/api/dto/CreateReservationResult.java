package com.seatengine.seatreservation.api.dto;

public record CreateReservationResult(
        ReservationResponse reservation,
        boolean created
) {
}
