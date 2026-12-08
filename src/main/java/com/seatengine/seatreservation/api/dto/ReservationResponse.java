package com.seatengine.seatreservation.api.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ReservationResponse(
        UUID id,
        long tripId,
        long seatId,
        int startStop,
        int endStop,
        String passengerName,
        String status,
        OffsetDateTime expiresAt,
        OffsetDateTime createdAt
) {
}
