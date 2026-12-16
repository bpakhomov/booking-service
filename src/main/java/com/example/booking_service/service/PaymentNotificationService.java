package com.example.booking_service.service;

import com.example.booking_service.dao.BookingDao;
import com.example.booking_service.dao.PaymentNotificationDao;
import com.example.booking_service.dao.SeatDao;
import com.example.booking_service.dto.PaymentResultRequest;
import com.example.booking_service.dto.PaymentResultResponse;
import com.example.booking_service.entity.Booking;
import com.example.booking_service.entity.IncomingPaymentStatus;
import com.example.booking_service.entity.NewPaymentNotificationParameters;
import com.example.booking_service.entity.PaymentNotification;
import com.example.booking_service.entity.PaymentNotificationOutcome;
import com.example.booking_service.entity.Seat;
import com.example.booking_service.exception.InvalidBookingStateException;
import com.example.booking_service.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
public class PaymentNotificationService {

    private final BookingDao bookingDao;
    private final SeatDao seatDao;
    private final PaymentNotificationDao paymentNotificationDao;
    private final Clock clock;

    public PaymentNotificationService(
            BookingDao bookingDao,
            SeatDao seatDao,
            PaymentNotificationDao paymentNotificationDao,
            Clock clock
    ) {
        this.bookingDao = bookingDao;
        this.seatDao = seatDao;
        this.paymentNotificationDao = paymentNotificationDao;
        this.clock = clock;
    }

    @Transactional
    public PaymentResultResponse processPaymentResult(Long bookingId, PaymentResultRequest request) {
        Optional<PaymentNotification> existingBeforeLock = paymentNotificationDao.findByPaymentId(request.paymentId());
        if (existingBeforeLock.isPresent()) {
            return buildDuplicateResponse(existingBeforeLock.get(), bookingId, request);
        }

        List<Long> seatIds = findBookingSeatIdsOrThrow(bookingId);
        seatDao.lockSeats(seatIds);

        Optional<PaymentNotification> existingUnderLock = paymentNotificationDao.findByPaymentId(request.paymentId());
        if (existingUnderLock.isPresent()) {
            return buildDuplicateResponse(existingUnderLock.get(), bookingId, request);
        }

        return applyNewPaymentNotification(bookingId, seatIds, request);
    }

    private PaymentResultResponse buildDuplicateResponse(
            PaymentNotification existing,
            Long bookingId,
            PaymentResultRequest request
    ) {
        if (!existing.getBookingId().equals(bookingId) || existing.getPaymentStatus() != request.status()) {
            throw new InvalidBookingStateException(
                    "Payment " + request.paymentId() + " was already processed with different booking or status"
            );
        }
        Booking booking = bookingDao.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        return new PaymentResultResponse(
                booking.getId(),
                existing.getPaymentId(),
                booking.getStatus(),
                existing.getOutcome()
        );
    }

    private List<Long> findBookingSeatIdsOrThrow(Long bookingId) {
        if (!bookingDao.existsById(bookingId)) {
            throw new ResourceNotFoundException("Booking not found: " + bookingId);
        }
        List<Long> seatIds = bookingDao.findSeatIdsByBookingIdOrdered(bookingId);
        if (seatIds.isEmpty()) {
            throw new IllegalStateException("Booking has no seats associated: " + bookingId);
        }
        return seatIds;
    }

    private PaymentResultResponse applyNewPaymentNotification(
            Long bookingId,
            List<Long> seatIds,
            PaymentResultRequest request
    ) {
        Booking booking = bookingDao.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        NotificationContext context = new NotificationContext(booking, seatIds, clock.instant());
        PaymentNotificationOutcome outcome = resolveOutcome(context, request.status());
        recordNotification(context, request, outcome);
        return new PaymentResultResponse(booking.getId(), request.paymentId(), booking.getStatus(), outcome);
    }

    private PaymentNotificationOutcome resolveOutcome(
            NotificationContext context,
            IncomingPaymentStatus paymentStatus
    ) {
        if (paymentStatus == IncomingPaymentStatus.FAILED) {
            return PaymentNotificationOutcome.IGNORED;
        }
        Booking booking = context.booking();
        if (!booking.isPending()) {
            return PaymentNotificationOutcome.REFUND_REQUIRED;
        }
        if (booking.isExpiredAt(context.now())) {
            booking.expire(context.now());
            seatDao.findByIdsOrdered(context.seatIds()).forEach(Seat::release);
            return PaymentNotificationOutcome.REFUND_REQUIRED;
        }
        booking.confirm(context.now());
        seatDao.findByIdsOrdered(context.seatIds()).forEach(Seat::markSold);
        return PaymentNotificationOutcome.CONFIRMED;
    }

    private void recordNotification(
            NotificationContext context,
            PaymentResultRequest request,
            PaymentNotificationOutcome outcome
    ) {
        NewPaymentNotificationParameters parameters = new NewPaymentNotificationParameters(
                request.paymentId(),
                context.booking(),
                request.status(),
                outcome,
                context.now()
        );
        paymentNotificationDao.save(PaymentNotification.record(parameters));
    }

    private record NotificationContext(Booking booking, List<Long> seatIds, Instant now) {
    }
}
