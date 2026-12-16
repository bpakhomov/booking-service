package com.example.booking_service.dto;

public record BookingPaymentContextResponse(
        Long bookingId,
        Long amount
) {
}
