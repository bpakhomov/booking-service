package com.example.booking_service.dto;

import com.example.booking_service.entity.SeatStatus;

public record SeatResponse(
        Long id,
        String rowLabel,
        Integer seatNumber,
        Long price,
        SeatStatus status
) {
}
