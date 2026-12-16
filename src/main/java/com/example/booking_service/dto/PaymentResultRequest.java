package com.example.booking_service.dto;

import com.example.booking_service.entity.IncomingPaymentStatus;
import jakarta.validation.constraints.NotNull;

public record PaymentResultRequest(
        @NotNull(message = "paymentId is required")
        Long paymentId,
        @NotNull(message = "status is required")
        IncomingPaymentStatus status
) {
}
