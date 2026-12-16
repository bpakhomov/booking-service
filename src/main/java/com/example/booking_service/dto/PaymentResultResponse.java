package com.example.booking_service.dto;

import com.example.booking_service.entity.BookingStatus;
import com.example.booking_service.entity.PaymentNotificationOutcome;

public record PaymentResultResponse(
        Long bookingId,
        Long paymentId,
        BookingStatus bookingStatus,
        PaymentNotificationOutcome outcome
) {
}
