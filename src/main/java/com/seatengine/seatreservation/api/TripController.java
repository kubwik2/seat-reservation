package com.seatengine.seatreservation.api;

import com.seatengine.seatreservation.api.dto.AvailableSeatResponse;
import com.seatengine.seatreservation.api.dto.TripSummaryResponse;
import com.seatengine.seatreservation.repository.TripRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/trips")
public class TripController {
    private final TripRepository tripRepository;

    public TripController(TripRepository tripRepository) {
        this.tripRepository = tripRepository;
    }

    @GetMapping
    public List<TripSummaryResponse> searchPossibleTrips(@RequestParam String fromCode, @RequestParam String toCode) {
        return tripRepository.findTrips(fromCode, toCode);
    }

    @GetMapping("/{tripId}/seats/available")
    public List<AvailableSeatResponse> getAvailableSeats(
            @PathVariable long tripId,
            @RequestParam int fromStop,
            @RequestParam int toStop) {
        if (toStop < fromStop) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "toStop must be greater than fromStop");
        }
        if (!tripRepository.existsTripById(tripId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found");
        }
        if (!tripRepository.routeHasStops(tripId, fromStop, toStop)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Route has not enough stops");
        }
        return tripRepository.findAvailableSeats(tripId, fromStop, toStop);
    }

}
