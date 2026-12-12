package com.seatengine.seatreservation.service;

import com.seatengine.seatreservation.config.SchedulingConfig;
import com.seatengine.seatreservation.repository.ReservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ReservationExpirationJob {
    private static final Logger logger = LoggerFactory.getLogger(ReservationExpirationJob.class);
    private final ReservationRepository reservationRepository;

    public ReservationExpirationJob(ReservationRepository reservationRepository) {
        this.reservationRepository = reservationRepository;
    }

    @Scheduled(fixedDelayString = "${app.reservation.expiration-poll-interval:PT30S}")
    public void expireOverdueHolds(){
        int expiredCount = reservationRepository.expireOverdueHolds();
        if (expiredCount > 0){
            logger.info("Expired {} overdue reservation hold(s)", expiredCount);
        }
    }
}
