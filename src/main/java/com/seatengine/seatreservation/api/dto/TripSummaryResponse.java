package com.seatengine.seatreservation.api.dto;

import java.time.OffsetDateTime;

public record TripSummaryResponse(
    long tripId,
    String routeCode,
    String routeName,
    String trainCode,
    int fromStop,
    int toStop,
    OffsetDateTime departsAt,
    OffsetDateTime arrivesAt
) {
}
