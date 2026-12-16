package com.example.booking_service.controller;

import com.example.booking_service.dto.SeatResponse;
import com.example.booking_service.service.SeatQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/events")
public class EventSeatController {

    private final SeatQueryService seatQueryService;

    public EventSeatController(SeatQueryService seatQueryService) {
        this.seatQueryService = seatQueryService;
    }

    @GetMapping("/{eventId}/seats")
    public List<SeatResponse> getEventSeats(@PathVariable Long eventId) {
        return seatQueryService.getEventSeats(eventId);
    }
}
