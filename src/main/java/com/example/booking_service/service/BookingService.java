package com.example.booking_service.service;

import com.example.booking_service.config.BookingExpirationProperties;
import com.example.booking_service.dao.BookingDao;
import com.example.booking_service.dao.EventDao;
import com.example.booking_service.dao.SeatDao;
import com.example.booking_service.dto.BookingPaymentContextResponse;
import com.example.booking_service.dto.BookingResponse;
import com.example.booking_service.dto.CreateBookingRequest;
import com.example.booking_service.entity.Booking;
import com.example.booking_service.entity.Event;
import com.example.booking_service.entity.NewBookingParameters;
import com.example.booking_service.entity.Seat;
import com.example.booking_service.exception.BookingExpiredException;
import com.example.booking_service.exception.InvalidBookingStateException;
import com.example.booking_service.exception.InvalidRequestException;
import com.example.booking_service.exception.ResourceNotFoundException;
import com.example.booking_service.exception.SeatsUnavailableException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class BookingService {

    private final EventDao eventDao;
    private final SeatDao seatDao;
    private final BookingDao bookingDao;
    private final BookingExpirationProperties expirationProperties;
    private final Clock clock;

    public BookingService(
            EventDao eventDao,
            SeatDao seatDao,
            BookingDao bookingDao,
            BookingExpirationProperties expirationProperties,
            Clock clock
    ) {
        this.eventDao = eventDao;
        this.seatDao = seatDao;
        this.bookingDao = bookingDao;
        this.expirationProperties = expirationProperties;
        this.clock = clock;
    }

    @Transactional
    public BookingResponse createBooking(CreateBookingRequest request) {
        List<Long> sortedSeatIds = normalizeAndSortSeatIds(request.seatIds());
        Event event = eventDao.findById(request.eventId())
                .orElseThrow(() -> new ResourceNotFoundException("Event not found: " + request.eventId()));

        seatDao.lockSeats(sortedSeatIds);
        List<Seat> seats = loadAndValidateAvailableSeats(event.getId(), sortedSeatIds);

        Booking booking = persistBookingWithHeldSeats(event, seats);
        return toBookingResponse(booking, sortedSeatIds);
    }

    @Transactional(readOnly = true)
    public BookingResponse getBooking(Long bookingId) {
        Booking booking = bookingDao.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        List<Long> seatIds = bookingDao.findSeatIdsByBookingIdOrdered(bookingId);
        return toBookingResponse(booking, seatIds);
    }

    @Transactional(readOnly = true)
    public BookingPaymentContextResponse getPaymentContext(Long bookingId) {
        Booking booking = bookingDao.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        return new BookingPaymentContextResponse(booking.getId(), booking.getTotalAmount());
    }

    @Transactional(noRollbackFor = BookingExpiredException.class)
    public BookingResponse cancelBooking(Long bookingId) {
        List<Long> seatIds = findBookingSeatIdsOrThrow(bookingId);
        seatDao.lockSeats(seatIds);

        Booking booking = bookingDao.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));
        Instant now = clock.instant();
        validateCancelableState(booking, seatIds, now);

        booking.cancel(now);
        releaseSeats(seatIds);
        return toBookingResponse(booking, seatIds);
    }

    private List<Long> normalizeAndSortSeatIds(List<Long> seatIds) {
        Set<Long> uniqueIds = new HashSet<>(seatIds);
        if (uniqueIds.size() != seatIds.size()) {
            throw new InvalidRequestException("Duplicate seat IDs are not allowed");
        }
        return seatIds.stream().sorted().toList();
    }

    private List<Seat> loadAndValidateAvailableSeats(Long eventId, List<Long> sortedSeatIds) {
        List<Seat> seats = seatDao.findByEventIdAndIdsOrdered(eventId, sortedSeatIds);
        if (seats.size() != sortedSeatIds.size()) {
            throw new ResourceNotFoundException("One or more seats do not belong to event: " + eventId);
        }
        boolean hasUnavailable = seats.stream().anyMatch(seat -> !seat.isAvailable());
        if (hasUnavailable) {
            throw new SeatsUnavailableException("One or more requested seats are already reserved or sold");
        }
        return seats;
    }

    private Booking persistBookingWithHeldSeats(Event event, List<Seat> seats) {
        Instant now = clock.instant();
        long totalAmount = seats.stream().mapToLong(Seat::getPrice).sum();
        NewBookingParameters parameters = new NewBookingParameters(
                event,
                totalAmount,
                now.plus(expirationProperties.ttl()),
                now
        );
        Booking booking = Booking.createPending(parameters);
        seats.forEach(Seat::hold);
        booking.addSeats(seats);
        return bookingDao.save(booking);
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

    private void validateCancelableState(Booking booking, List<Long> seatIds, Instant now) {
        if (!booking.isPending()) {
            throw new InvalidBookingStateException(
                    "Only PENDING booking can be cancelled, current status: " + booking.getStatus()
            );
        }
        if (booking.isExpiredAt(now)) {
            booking.expire(now);
            releaseSeats(seatIds);
            throw new BookingExpiredException("Booking has already expired: " + booking.getId());
        }
    }

    private void releaseSeats(List<Long> seatIds) {
        seatDao.findByIdsOrdered(seatIds).forEach(Seat::release);
    }

    private BookingResponse toBookingResponse(Booking booking, List<Long> seatIds) {
        return new BookingResponse(
                booking.getId(),
                booking.getEventId(),
                seatIds,
                booking.getTotalAmount(),
                booking.getStatus(),
                booking.getExpiresAt(),
                booking.getCreatedAt()
        );
    }
}
