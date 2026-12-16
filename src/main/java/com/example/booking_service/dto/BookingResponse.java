package com.example.booking_service.dto;

import com.example.booking_service.entity.BookingStatus;

import java.time.Instant;
import java.util.List;

public record BookingResponse(
        Long id,
        Long eventId,
        List<Long> seatIds,
        Long totalAmount,
        BookingStatus status,
        Instant expiresAt,
        Instant createdAt
) {
}
