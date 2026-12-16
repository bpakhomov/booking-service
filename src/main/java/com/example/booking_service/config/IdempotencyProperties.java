package com.example.booking_service.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "idempotency")
public record IdempotencyProperties(
        long waitTimeoutMs,
        long pollIntervalMs,
        long lockTimeoutMs
) {
}
