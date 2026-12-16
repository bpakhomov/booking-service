package com.example.booking_service.dao;

import com.example.booking_service.entity.Event;
import org.hibernate.SessionFactory;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class EventDao {

    private final SessionFactory sessionFactory;

    public EventDao(SessionFactory sessionFactory) {
        this.sessionFactory = sessionFactory;
    }

    public boolean existsById(Long eventId) {
        Long count = sessionFactory.getCurrentSession()
                .createQuery("SELECT COUNT(e.id) FROM Event e WHERE e.id = :eventId", Long.class)
                .setParameter("eventId", eventId)
                .getSingleResult();
        return count > 0;
    }

    public Optional<Event> findById(Long eventId) {
        return Optional.ofNullable(sessionFactory.getCurrentSession().find(Event.class, eventId));
    }
}
