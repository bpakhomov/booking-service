package com.example.booking_service.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class BookingExpirationScheduler {

    private final BookingExpirationService bookingExpirationService;

    public BookingExpirationScheduler(BookingExpirationService bookingExpirationService) {
        this.bookingExpirationService = bookingExpirationService;
    }

    @Scheduled(fixedDelayString = "${booking.expiration.fixed-delay-ms:1000}")
    public void releaseExpiredBookings() {
        List<Long> expiredBookingIds = bookingExpirationService.findExpiredPendingBookingIds();
        for (Long bookingId : expiredBookingIds) {
            bookingExpirationService.expireBookingIfPossible(bookingId);
        }
    }
}
