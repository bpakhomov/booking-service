package com.example.booking_service.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "payment_notifications")
public class PaymentNotification {

    @Id
    @Column(name = "payment_id", nullable = false)
    private Long paymentId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 32)
    private IncomingPaymentStatus paymentStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, length = 32)
    private PaymentNotificationOutcome outcome;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    protected PaymentNotification() {
    }

    public static PaymentNotification record(NewPaymentNotificationParameters parameters) {
        PaymentNotification notification = new PaymentNotification();
        notification.paymentId = parameters.paymentId();
        notification.booking = parameters.booking();
        notification.paymentStatus = parameters.paymentStatus();
        notification.outcome = parameters.outcome();
        notification.processedAt = parameters.processedAt();
        return notification;
    }

    public Long getPaymentId() {
        return paymentId;
    }

    public Long getBookingId() {
        return booking.getId();
    }

    public IncomingPaymentStatus getPaymentStatus() {
        return paymentStatus;
    }

    public PaymentNotificationOutcome getOutcome() {
        return outcome;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }
}
