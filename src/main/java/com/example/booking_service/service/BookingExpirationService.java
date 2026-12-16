package com.example.booking_service.service;

import com.example.booking_service.config.BookingExpirationProperties;
import com.example.booking_service.dao.BookingDao;
import com.example.booking_service.dao.SeatDao;
import com.example.booking_service.entity.Booking;
import com.example.booking_service.entity.Seat;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
public class BookingExpirationService {

    private final BookingDao bookingDao;
    private final SeatDao seatDao;
    private final BookingExpirationProperties properties;
    private final Clock clock;

    public BookingExpirationService(
            BookingDao bookingDao,
            SeatDao seatDao,
            BookingExpirationProperties properties,
            Clock clock
    ) {
        this.bookingDao = bookingDao;
        this.seatDao = seatDao;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Long> findExpiredPendingBookingIds() {
        return bookingDao.findExpiredPendingIds(clock.instant(), properties.batchSize());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean expireBookingIfPossible(Long bookingId) {
        List<Long> seatIds = bookingDao.findSeatIdsByBookingIdOrdered(bookingId);
        if (seatIds.isEmpty()) {
            return false;
        }
        if (!seatDao.tryLockSeats(seatIds)) {
            markRollbackOnly();
            return false;
        }
        return expireLockedBooking(bookingId, seatIds);
    }

    private boolean expireLockedBooking(Long bookingId, List<Long> seatIds) {
        Optional<Booking> bookingOptional = bookingDao.findById(bookingId);
        Instant now = clock.instant();
        if (bookingOptional.isEmpty()) {
            return false;
        }
        Booking booking = bookingOptional.get();
        if (!booking.isPending() || !booking.isExpiredAt(now)) {
            return false;
        }
        booking.expire(now);
        seatDao.findByIdsOrdered(seatIds).forEach(Seat::release);
        return true;
    }

    private void markRollbackOnly() {
        TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
    }
}
