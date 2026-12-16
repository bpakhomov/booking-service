package com.example.booking_service.dao;

import com.example.booking_service.entity.PaymentNotification;
import org.hibernate.SessionFactory;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class PaymentNotificationDao {

    private final SessionFactory sessionFactory;

    public PaymentNotificationDao(SessionFactory sessionFactory) {
        this.sessionFactory = sessionFactory;
    }

    public Optional<PaymentNotification> findByPaymentId(Long paymentId) {
        return Optional.ofNullable(sessionFactory.getCurrentSession().find(PaymentNotification.class, paymentId));
    }

    public void save(PaymentNotification notification) {
        sessionFactory.getCurrentSession().persist(notification);
    }
}
