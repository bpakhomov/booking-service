package com.example.booking_service.dao;

import com.example.booking_service.entity.Booking;
import com.example.booking_service.entity.BookingStatus;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public class BookingDao {

    private final SessionFactory sessionFactory;

    public BookingDao(SessionFactory sessionFactory) {
        this.sessionFactory = sessionFactory;
    }

    public Booking save(Booking booking) {
        Session session = sessionFactory.getCurrentSession();
        session.persist(booking);
        session.flush();
        return booking;
    }

    public boolean existsById(Long bookingId) {
        Long count = sessionFactory.getCurrentSession()
                .createQuery("SELECT COUNT(b.id) FROM Booking b WHERE b.id = :bookingId", Long.class)
                .setParameter("bookingId", bookingId)
                .getSingleResult();
        return count > 0;
    }

    public Optional<Booking> findById(Long bookingId) {
        return Optional.ofNullable(sessionFactory.getCurrentSession().find(Booking.class, bookingId));
    }

    public List<Long> findSeatIdsByBookingIdOrdered(Long bookingId) {
        return sessionFactory.getCurrentSession()
                .createQuery(
                        "SELECT s.id FROM Booking b JOIN b.seats s WHERE b.id = :bookingId ORDER BY s.id ASC",
                        Long.class
                )
                .setParameter("bookingId", bookingId)
                .getResultList();
    }

    public List<Long> findExpiredPendingIds(Instant now, int batchSize) {
        return sessionFactory.getCurrentSession()
                .createQuery(
                        "SELECT b.id FROM Booking b WHERE b.status = :status AND b.expiresAt <= :now ORDER BY b.id ASC",
                        Long.class
                )
                .setParameter("status", BookingStatus.PENDING)
                .setParameter("now", now)
                .setMaxResults(batchSize)
                .getResultList();
    }
}
