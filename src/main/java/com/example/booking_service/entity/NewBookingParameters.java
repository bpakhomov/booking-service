package com.example.booking_service.entity;

import java.time.Instant;

public record NewBookingParameters(
        Event event,
        long totalAmount,
        Instant expiresAt,
        Instant createdAt
) {
}
