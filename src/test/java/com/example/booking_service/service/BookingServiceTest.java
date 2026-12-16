package com.example.booking_service.service;

import com.example.booking_service.config.BookingExpirationProperties;
import com.example.booking_service.dao.BookingDao;
import com.example.booking_service.dao.EventDao;
import com.example.booking_service.dao.SeatDao;
import com.example.booking_service.dto.BookingResponse;
import com.example.booking_service.dto.CreateBookingRequest;
import com.example.booking_service.entity.Booking;
import com.example.booking_service.entity.BookingStatus;
import com.example.booking_service.entity.Event;
import com.example.booking_service.entity.NewBookingParameters;
import com.example.booking_service.entity.Seat;
import com.example.booking_service.entity.SeatStatus;
import com.example.booking_service.exception.BookingExpiredException;
import com.example.booking_service.exception.InvalidBookingStateException;
import com.example.booking_service.exception.InvalidRequestException;
import com.example.booking_service.exception.ResourceNotFoundException;
import com.example.booking_service.exception.SeatsUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BookingServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-15T12:00:00Z");
    private static final Duration BOOKING_TTL = Duration.ofMinutes(2);

    private EventDao eventDao;
    private SeatDao seatDao;
    private BookingDao bookingDao;
    private BookingService bookingService;

    @BeforeEach
    void setUp() {
        eventDao = mock(EventDao.class);
        seatDao = mock(SeatDao.class);
        bookingDao = mock(BookingDao.class);
        BookingExpirationProperties properties = new BookingExpirationProperties(BOOKING_TTL, 1000L, 100);
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        bookingService = new BookingService(eventDao, seatDao, bookingDao, properties, fixedClock);
    }

    @Nested
    class CreateBookingTests {

        @Test
        void createsBookingAndHoldsSeatsInSortedLockOrder() {
            Event event = createEvent(1L);
            Seat firstSeat = createSeat(1L, event, 1500L);
            Seat secondSeat = createSeat(2L, event, 1000L);
            when(eventDao.findById(1L)).thenReturn(Optional.of(event));
            when(seatDao.findByEventIdAndIdsOrdered(1L, List.of(1L, 2L))).thenReturn(List.of(firstSeat, secondSeat));
            when(bookingDao.save(any(Booking.class))).thenAnswer(invocation -> {
                Booking saved = invocation.getArgument(0);
                assertThat(saved.getSeats()).containsExactly(firstSeat, secondSeat);
                ReflectionTestUtils.setField(saved, "id", 10L);
                return saved;
            });

            BookingResponse response = bookingService.createBooking(new CreateBookingRequest(1L, List.of(2L, 1L)));

            assertThat(response.id()).isEqualTo(10L);
            assertThat(response.seatIds()).containsExactly(1L, 2L);
            assertThat(response.totalAmount()).isEqualTo(2500L);
            assertThat(response.status()).isEqualTo(BookingStatus.PENDING);
            assertThat(response.expiresAt()).isEqualTo(FIXED_NOW.plus(BOOKING_TTL));
            assertThat(firstSeat.getStatus()).isEqualTo(SeatStatus.HELD);
            assertThat(secondSeat.getStatus()).isEqualTo(SeatStatus.HELD);
            verify(seatDao).lockSeats(List.of(1L, 2L));
        }

        @Test
        void rejectsDuplicateSeatIds() {
            CreateBookingRequest request = new CreateBookingRequest(1L, List.of(1L, 1L));

            assertThatThrownBy(() -> bookingService.createBooking(request))
                    .isInstanceOf(InvalidRequestException.class);
            verifyNoInteractions(seatDao, bookingDao);
        }

        @Test
        void throwsConflictAndLeavesFreeSeatsUntouchedWhenAnySeatUnavailable() {
            Event event = createEvent(1L);
            Seat freeSeat = createSeat(1L, event, 1500L);
            Seat heldSeat = createSeat(2L, event, 1000L);
            heldSeat.hold();
            when(eventDao.findById(1L)).thenReturn(Optional.of(event));
            when(seatDao.findByEventIdAndIdsOrdered(1L, List.of(1L, 2L))).thenReturn(List.of(freeSeat, heldSeat));

            assertThatThrownBy(() -> bookingService.createBooking(new CreateBookingRequest(1L, List.of(1L, 2L))))
                    .isInstanceOf(SeatsUnavailableException.class);

            assertThat(freeSeat.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
            verify(bookingDao, never()).save(any());
        }

        @Test
        void throwsNotFoundWhenEventDoesNotExist() {
            when(eventDao.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> bookingService.createBooking(new CreateBookingRequest(99L, List.of(1L))))
                    .isInstanceOf(ResourceNotFoundException.class);
            verifyNoInteractions(seatDao);
        }
    }

    @Nested
    class CancelBookingTests {

        @Test
        void cancelsActivePendingBookingAndReleasesSeats() {
            Event event = createEvent(1L);
            Seat seat = createSeat(1L, event, 1500L);
            seat.hold();
            Booking booking = createPendingBooking(10L, event, FIXED_NOW.plusSeconds(60));
            when(bookingDao.existsById(10L)).thenReturn(true);
            when(bookingDao.findSeatIdsByBookingIdOrdered(10L)).thenReturn(List.of(1L));
            when(bookingDao.findById(10L)).thenReturn(Optional.of(booking));
            when(seatDao.findByIdsOrdered(List.of(1L))).thenReturn(List.of(seat));

            BookingResponse response = bookingService.cancelBooking(10L);

            assertThat(response.status()).isEqualTo(BookingStatus.CANCELLED);
            assertThat(seat.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
            verify(seatDao).lockSeats(List.of(1L));
        }

        @Test
        void marksExpiredPendingBookingAsExpiredAndThrowsConflict() {
            Event event = createEvent(1L);
            Seat seat = createSeat(1L, event, 1500L);
            seat.hold();
            Booking expiredBooking = createPendingBooking(10L, event, FIXED_NOW.minusSeconds(1));
            when(bookingDao.existsById(10L)).thenReturn(true);
            when(bookingDao.findSeatIdsByBookingIdOrdered(10L)).thenReturn(List.of(1L));
            when(bookingDao.findById(10L)).thenReturn(Optional.of(expiredBooking));
            when(seatDao.findByIdsOrdered(List.of(1L))).thenReturn(List.of(seat));

            assertThatThrownBy(() -> bookingService.cancelBooking(10L))
                    .isInstanceOf(BookingExpiredException.class);

            assertThat(expiredBooking.getStatus()).isEqualTo(BookingStatus.EXPIRED);
            assertThat(seat.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
        }

        @ParameterizedTest
        @EnumSource(value = BookingStatus.class, names = {"CONFIRMED", "CANCELLED", "EXPIRED"})
        void rejectsCancellationForNonPendingStatuses(BookingStatus nonPendingStatus) {
            Event event = createEvent(1L);
            Booking booking = createPendingBooking(10L, event, FIXED_NOW.plusSeconds(60));
            ReflectionTestUtils.setField(booking, "status", nonPendingStatus);
            when(bookingDao.existsById(10L)).thenReturn(true);
            when(bookingDao.findSeatIdsByBookingIdOrdered(10L)).thenReturn(List.of(1L));
            when(bookingDao.findById(10L)).thenReturn(Optional.of(booking));

            assertThatThrownBy(() -> bookingService.cancelBooking(10L))
                    .isInstanceOf(InvalidBookingStateException.class);
        }
    }

    private Event createEvent(Long id) {
        Event event = new Event("Concert", FIXED_NOW.plusSeconds(3600), FIXED_NOW);
        ReflectionTestUtils.setField(event, "id", id);
        return event;
    }

    private Seat createSeat(Long id, Event event, Long price) {
        Seat seat = new Seat(event, "A", id.intValue(), price);
        ReflectionTestUtils.setField(seat, "id", id);
        return seat;
    }

    private Booking createPendingBooking(Long id, Event event, Instant expiresAt) {
        Booking booking = Booking.createPending(new NewBookingParameters(event, 1500L, expiresAt, FIXED_NOW));
        ReflectionTestUtils.setField(booking, "id", id);
        return booking;
    }
}
