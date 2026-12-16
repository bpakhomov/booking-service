package com.example.booking_service.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record CreateBookingRequest(
        @NotNull(message = "eventId is required")
        Long eventId,
        @NotEmpty(message = "seatIds must not be empty")
        List<@NotNull(message = "seatId must not be null") Long> seatIds
) {
}
