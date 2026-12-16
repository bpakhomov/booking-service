package com.example.booking_service.dao;

import com.example.booking_service.entity.Seat;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class SeatDao {

    private final SessionFactory sessionFactory;

    public SeatDao(SessionFactory sessionFactory) {
        this.sessionFactory = sessionFactory;
    }

    public List<Seat> findAllByEventIdOrdered(Long eventId) {
        return sessionFactory.getCurrentSession()
                .createQuery(
                        "SELECT s FROM Seat s WHERE s.event.id = :eventId ORDER BY s.rowLabel ASC, s.seatNumber ASC, s.id ASC",
                        Seat.class
                )
                .setParameter("eventId", eventId)
                .getResultList();
    }

    public List<Seat> findByEventIdAndIdsOrdered(Long eventId, List<Long> seatIds) {
        if (seatIds.isEmpty()) {
            return List.of();
        }
        return sessionFactory.getCurrentSession()
                .createQuery(
                        "SELECT s FROM Seat s WHERE s.event.id = :eventId AND s.id IN (:seatIds) ORDER BY s.id ASC",
                        Seat.class
                )
                .setParameter("eventId", eventId)
                .setParameter("seatIds", seatIds)
                .getResultList();
    }

    public List<Seat> findByIdsOrdered(List<Long> seatIds) {
        if (seatIds.isEmpty()) {
            return List.of();
        }
        return sessionFactory.getCurrentSession()
                .createQuery("SELECT s FROM Seat s WHERE s.id IN (:seatIds) ORDER BY s.id ASC", Seat.class)
                .setParameter("seatIds", seatIds)
                .getResultList();
    }

    public void lockSeats(List<Long> sortedSeatIds) {
        Session session = sessionFactory.getCurrentSession();
        for (Long seatId : sortedSeatIds) {
            session.createNativeQuery("SELECT pg_advisory_xact_lock(:seatId)", Object.class)
                    .setParameter("seatId", seatId)
                    .getSingleResult();
        }
    }

    public boolean tryLockSeats(List<Long> sortedSeatIds) {
        Session session = sessionFactory.getCurrentSession();
        for (Long seatId : sortedSeatIds) {
            Boolean acquired = session.createNativeQuery("SELECT pg_try_advisory_xact_lock(:seatId)", Boolean.class)
                    .setParameter("seatId", seatId)
                    .getSingleResult();
            if (!Boolean.TRUE.equals(acquired)) {
                return false;
            }
        }
        return true;
    }
}
