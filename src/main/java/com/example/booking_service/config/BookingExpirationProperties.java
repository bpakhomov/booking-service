package com.example.booking_service.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "booking.expiration")
public record BookingExpirationProperties(
        Duration ttl,
        long fixedDelayMs,
        int batchSize
) {
}
