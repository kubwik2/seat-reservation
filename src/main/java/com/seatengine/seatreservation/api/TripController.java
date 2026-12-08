package com.seatengine.seatreservation.api;

import com.seatengine.seatreservation.api.dto.TripSummaryResponse;
import com.seatengine.seatreservation.repository.TripRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/trips")
public class TripController {
    private final TripRepository tripRepository;

    public TripController(TripRepository tripRepository) {
        this.tripRepository = tripRepository;
    }

    @GetMapping
    public List<TripSummaryResponse> search(@RequestParam String fromCode, @RequestParam String toCode) {
        return tripRepository.findTrips(fromCode,toCode);
    }
}
