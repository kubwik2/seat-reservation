package com.seatengine.seatreservation.api.dto;

public record AvailableSeatResponse(
        long seatId,
        int coachNumber,
        String seatNumber,
        String seatClass
) {
}
