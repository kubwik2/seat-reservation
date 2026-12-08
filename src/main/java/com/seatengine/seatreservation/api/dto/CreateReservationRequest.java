package com.seatengine.seatreservation.api.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateReservationRequest(
        @NotNull Long tripId,
        @NotNull Long seatId,
        @NotNull @Min(1) Integer startStop,
        @NotNull @Min(2) Integer endStop,
        @NotBlank String passengerName

) {
}
