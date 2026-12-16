package com.example.booking_service.entity;

import java.time.Instant;

public record NewPaymentNotificationParameters(
        Long paymentId,
        Booking booking,
        IncomingPaymentStatus paymentStatus,
        PaymentNotificationOutcome outcome,
        Instant processedAt
) {
}
