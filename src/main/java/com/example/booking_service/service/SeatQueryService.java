package com.example.booking_service.service;

import com.example.booking_service.dao.EventDao;
import com.example.booking_service.dao.SeatDao;
import com.example.booking_service.dto.SeatResponse;
import com.example.booking_service.entity.Seat;
import com.example.booking_service.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class SeatQueryService {

    private final EventDao eventDao;
    private final SeatDao seatDao;

    public SeatQueryService(EventDao eventDao, SeatDao seatDao) {
        this.eventDao = eventDao;
        this.seatDao = seatDao;
    }

    @Transactional(readOnly = true)
    public List<SeatResponse> getEventSeats(Long eventId) {
        if (!eventDao.existsById(eventId)) {
            throw new ResourceNotFoundException("Event not found: " + eventId);
        }
        return seatDao.findAllByEventIdOrdered(eventId).stream()
                .map(this::toSeatResponse)
                .toList();
    }

    private SeatResponse toSeatResponse(Seat seat) {
        return new SeatResponse(
                seat.getId(),
                seat.getRowLabel(),
                seat.getSeatNumber(),
                seat.getPrice(),
                seat.getStatus()
        );
    }
}
