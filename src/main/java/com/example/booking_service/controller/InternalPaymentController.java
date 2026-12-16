package com.example.booking_service.controller;

import com.example.booking_service.dto.BookingPaymentContextResponse;
import com.example.booking_service.dto.PaymentResultRequest;
import com.example.booking_service.dto.PaymentResultResponse;
import com.example.booking_service.service.BookingService;
import com.example.booking_service.service.PaymentNotificationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/bookings")
public class InternalPaymentController {

    private final BookingService bookingService;
    private final PaymentNotificationService paymentNotificationService;

    public InternalPaymentController(
            BookingService bookingService,
            PaymentNotificationService paymentNotificationService
    ) {
        this.bookingService = bookingService;
        this.paymentNotificationService = paymentNotificationService;
    }

    @GetMapping("/{id}/payment-context")
    public BookingPaymentContextResponse getPaymentContext(@PathVariable Long id) {
        return bookingService.getPaymentContext(id);
    }

    @PostMapping("/{id}/payment-result")
    public PaymentResultResponse handlePaymentResult(
            @PathVariable Long id,
            @Valid @RequestBody PaymentResultRequest request
    ) {
        return paymentNotificationService.processPaymentResult(id, request);
    }
}
