package com.example.booking_service.service;

import com.example.booking_service.config.BookingExpirationProperties;
import com.example.booking_service.dao.BookingDao;
import com.example.booking_service.dao.SeatDao;
import com.example.booking_service.entity.Booking;
import com.example.booking_service.entity.BookingStatus;
import com.example.booking_service.entity.Event;
import com.example.booking_service.entity.NewBookingParameters;
import com.example.booking_service.entity.Seat;
import com.example.booking_service.entity.SeatStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BookingExpirationServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-15T12:00:00Z");

    private BookingDao bookingDao;
    private SeatDao seatDao;
    private BookingExpirationService expirationService;

    @BeforeEach
    void setUp() {
        bookingDao = mock(BookingDao.class);
        seatDao = mock(SeatDao.class);
        BookingExpirationProperties properties = new BookingExpirationProperties(Duration.ofMinutes(2), 1000L, 100);
        expirationService = new BookingExpirationService(
                bookingDao, seatDao, properties, Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );
    }

    @Nested
    class ExpireBookingIfPossibleTests {

        @Test
        void expiresOverdueBookingAndReleasesSeatsWhenLockAcquired() {
            Event event = new Event("Concert", FIXED_NOW.plusSeconds(3600), FIXED_NOW);
            Seat seat = new Seat(event, "A", 1, 1500L);
            ReflectionTestUtils.setField(seat, "id", 1L);
            seat.hold();
            Booking expired = Booking.createPending(
                    new NewBookingParameters(event, 1500L, FIXED_NOW.minusSeconds(1), FIXED_NOW.minusSeconds(121))
            );
            ReflectionTestUtils.setField(expired, "id", 10L);
            when(bookingDao.findSeatIdsByBookingIdOrdered(10L)).thenReturn(List.of(1L));
            when(seatDao.tryLockSeats(List.of(1L))).thenReturn(true);
            when(bookingDao.findById(10L)).thenReturn(Optional.of(expired));
            when(seatDao.findByIdsOrdered(List.of(1L))).thenReturn(List.of(seat));

            boolean result = expirationService.expireBookingIfPossible(10L);

            assertThat(result).isTrue();
            assertThat(expired.getStatus()).isEqualTo(BookingStatus.EXPIRED);
            assertThat(seat.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
        }

        @Test
        void returnsFalseWhenBookingIsNotYetExpired() {
            Event event = new Event("Concert", FIXED_NOW.plusSeconds(3600), FIXED_NOW);
            Booking active = Booking.createPending(
                    new NewBookingParameters(event, 1500L, FIXED_NOW.plusSeconds(30), FIXED_NOW)
            );
            ReflectionTestUtils.setField(active, "id", 10L);
            when(bookingDao.findSeatIdsByBookingIdOrdered(10L)).thenReturn(List.of(1L));
            when(seatDao.tryLockSeats(List.of(1L))).thenReturn(true);
            when(bookingDao.findById(10L)).thenReturn(Optional.of(active));

            boolean result = expirationService.expireBookingIfPossible(10L);

            assertThat(result).isFalse();
            assertThat(active.getStatus()).isEqualTo(BookingStatus.PENDING);
            verify(seatDao, never()).findByIdsOrdered(List.of(1L));
        }
    }
}
