package com.example.booking_service.service;

import com.example.booking_service.dao.BookingDao;
import com.example.booking_service.dao.PaymentNotificationDao;
import com.example.booking_service.dao.SeatDao;
import com.example.booking_service.dto.PaymentResultRequest;
import com.example.booking_service.dto.PaymentResultResponse;
import com.example.booking_service.entity.Booking;
import com.example.booking_service.entity.BookingStatus;
import com.example.booking_service.entity.Event;
import com.example.booking_service.entity.IncomingPaymentStatus;
import com.example.booking_service.entity.NewBookingParameters;
import com.example.booking_service.entity.NewPaymentNotificationParameters;
import com.example.booking_service.entity.PaymentNotification;
import com.example.booking_service.entity.PaymentNotificationOutcome;
import com.example.booking_service.entity.Seat;
import com.example.booking_service.entity.SeatStatus;
import com.example.booking_service.exception.InvalidBookingStateException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentNotificationServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-15T12:00:00Z");

    private BookingDao bookingDao;
    private SeatDao seatDao;
    private PaymentNotificationDao paymentNotificationDao;
    private PaymentNotificationService paymentNotificationService;

    @BeforeEach
    void setUp() {
        bookingDao = mock(BookingDao.class);
        seatDao = mock(SeatDao.class);
        paymentNotificationDao = mock(PaymentNotificationDao.class);
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        paymentNotificationService = new PaymentNotificationService(
                bookingDao, seatDao, paymentNotificationDao, fixedClock
        );
    }

    @Nested
    class ProcessPaymentResultTests {

        @Test
        void confirmsActivePendingBookingOnSucceededPayment() {
            Booking booking = createBooking(10L, FIXED_NOW.plusSeconds(60));
            Seat seat = createHeldSeat(1L);
            when(paymentNotificationDao.findByPaymentId(100L)).thenReturn(Optional.empty());
            when(bookingDao.existsById(10L)).thenReturn(true);
            when(bookingDao.findSeatIdsByBookingIdOrdered(10L)).thenReturn(List.of(1L));
            when(bookingDao.findById(10L)).thenReturn(Optional.of(booking));
            when(seatDao.findByIdsOrdered(List.of(1L))).thenReturn(List.of(seat));

            PaymentResultResponse response = paymentNotificationService.processPaymentResult(
                    10L, new PaymentResultRequest(100L, IncomingPaymentStatus.SUCCEEDED)
            );

            assertThat(response.bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
            assertThat(response.outcome()).isEqualTo(PaymentNotificationOutcome.CONFIRMED);
            assertThat(seat.getStatus()).isEqualTo(SeatStatus.SOLD);
            verify(paymentNotificationDao).save(any(PaymentNotification.class));
        }

        @Test
        void leavesPendingBookingUnchangedOnFailedPayment() {
            Booking booking = createBooking(10L, FIXED_NOW.plusSeconds(60));
            when(paymentNotificationDao.findByPaymentId(101L)).thenReturn(Optional.empty());
            when(bookingDao.existsById(10L)).thenReturn(true);
            when(bookingDao.findSeatIdsByBookingIdOrdered(10L)).thenReturn(List.of(1L));
            when(bookingDao.findById(10L)).thenReturn(Optional.of(booking));

            PaymentResultResponse response = paymentNotificationService.processPaymentResult(
                    10L, new PaymentResultRequest(101L, IncomingPaymentStatus.FAILED)
            );

            assertThat(response.bookingStatus()).isEqualTo(BookingStatus.PENDING);
            assertThat(response.outcome()).isEqualTo(PaymentNotificationOutcome.IGNORED);
            verify(seatDao, never()).findByIdsOrdered(any());
        }

        @Test
        void expiresBookingAndRequestsRefundWhenSucceededPaymentArrivesAfterExpiration() {
            Booking expiredBooking = createBooking(10L, FIXED_NOW.minusSeconds(5));
            Seat seat = createHeldSeat(1L);
            when(paymentNotificationDao.findByPaymentId(102L)).thenReturn(Optional.empty());
            when(bookingDao.existsById(10L)).thenReturn(true);
            when(bookingDao.findSeatIdsByBookingIdOrdered(10L)).thenReturn(List.of(1L));
            when(bookingDao.findById(10L)).thenReturn(Optional.of(expiredBooking));
            when(seatDao.findByIdsOrdered(List.of(1L))).thenReturn(List.of(seat));

            PaymentResultResponse response = paymentNotificationService.processPaymentResult(
                    10L, new PaymentResultRequest(102L, IncomingPaymentStatus.SUCCEEDED)
            );

            assertThat(response.bookingStatus()).isEqualTo(BookingStatus.EXPIRED);
            assertThat(response.outcome()).isEqualTo(PaymentNotificationOutcome.REFUND_REQUIRED);
            assertThat(seat.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
        }

        @Test
        void requestsRefundWhenBookingAlreadyCancelled() {
            Booking cancelledBooking = createBooking(10L, FIXED_NOW.plusSeconds(60));
            cancelledBooking.cancel(FIXED_NOW.minusSeconds(10));
            when(paymentNotificationDao.findByPaymentId(103L)).thenReturn(Optional.empty());
            when(bookingDao.existsById(10L)).thenReturn(true);
            when(bookingDao.findSeatIdsByBookingIdOrdered(10L)).thenReturn(List.of(1L));
            when(bookingDao.findById(10L)).thenReturn(Optional.of(cancelledBooking));

            PaymentResultResponse response = paymentNotificationService.processPaymentResult(
                    10L, new PaymentResultRequest(103L, IncomingPaymentStatus.SUCCEEDED)
            );

            assertThat(response.bookingStatus()).isEqualTo(BookingStatus.CANCELLED);
            assertThat(response.outcome()).isEqualTo(PaymentNotificationOutcome.REFUND_REQUIRED);
        }

        @Test
        void returnsPreviousOutcomeWithoutModifyingBookingOnDuplicatePaymentId() {
            Booking confirmedBooking = createBooking(10L, FIXED_NOW.plusSeconds(60));
            confirmedBooking.confirm(FIXED_NOW.minusSeconds(10));
            PaymentNotification existing = PaymentNotification.record(new NewPaymentNotificationParameters(
                    100L, confirmedBooking, IncomingPaymentStatus.SUCCEEDED,
                    PaymentNotificationOutcome.CONFIRMED, FIXED_NOW.minusSeconds(10)
            ));
            when(paymentNotificationDao.findByPaymentId(100L)).thenReturn(Optional.of(existing));
            when(bookingDao.findById(10L)).thenReturn(Optional.of(confirmedBooking));

            PaymentResultResponse response = paymentNotificationService.processPaymentResult(
                    10L, new PaymentResultRequest(100L, IncomingPaymentStatus.SUCCEEDED)
            );

            assertThat(response.outcome()).isEqualTo(PaymentNotificationOutcome.CONFIRMED);
            verify(seatDao, never()).lockSeats(any());
            verify(paymentNotificationDao, never()).save(any());
        }

        @Test
        void throwsConflictWhenDuplicatePaymentIdTargetsDifferentBooking() {
            Booking booking = createBooking(10L, FIXED_NOW.plusSeconds(60));
            PaymentNotification existing = PaymentNotification.record(new NewPaymentNotificationParameters(
                    100L, booking, IncomingPaymentStatus.SUCCEEDED,
                    PaymentNotificationOutcome.CONFIRMED, FIXED_NOW.minusSeconds(10)
            ));
            when(paymentNotificationDao.findByPaymentId(100L)).thenReturn(Optional.of(existing));

            assertThatThrownBy(() -> paymentNotificationService.processPaymentResult(
                    99L, new PaymentResultRequest(100L, IncomingPaymentStatus.SUCCEEDED)
            )).isInstanceOf(InvalidBookingStateException.class);
        }
    }

    private Booking createBooking(Long id, Instant expiresAt) {
        Event event = new Event("Concert", FIXED_NOW.plusSeconds(3600), FIXED_NOW);
        ReflectionTestUtils.setField(event, "id", 1L);
        Booking booking = Booking.createPending(new NewBookingParameters(event, 1500L, expiresAt, FIXED_NOW));
        ReflectionTestUtils.setField(booking, "id", id);
        return booking;
    }

    private Seat createHeldSeat(Long id) {
        Event event = new Event("Concert", FIXED_NOW.plusSeconds(3600), FIXED_NOW);
        ReflectionTestUtils.setField(event, "id", 1L);
        Seat seat = new Seat(event, "A", id.intValue(), 1500L);
        ReflectionTestUtils.setField(seat, "id", id);
        seat.hold();
        return seat;
    }
}
