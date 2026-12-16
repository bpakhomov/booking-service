package com.example.booking_service.dao;

import com.example.booking_service.entity.IdempotencyKey;
import com.example.booking_service.entity.IdempotencyKey.IdempotencyStatus;
import org.hibernate.SessionFactory;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
public class IdempotencyKeyDao {

    private final SessionFactory sessionFactory;

    public IdempotencyKeyDao(SessionFactory sessionFactory) {
        this.sessionFactory = sessionFactory;
    }

    public Optional<IdempotencyKey> findByKey(String key) {
        return Optional.ofNullable(sessionFactory.getCurrentSession().find(IdempotencyKey.class, key));
    }

    public boolean tryInsertInProgress(String key, String requestHash, Instant now) {
        int inserted = sessionFactory.getCurrentSession()
                .createNativeMutationQuery("""
                        INSERT INTO idempotency_keys (idempotency_key, request_hash, status, created_at, updated_at)
                        VALUES (:key, :requestHash, :status, :now, :now)
                        ON CONFLICT (idempotency_key) DO NOTHING
                        """)
                .setParameter("key", key)
                .setParameter("requestHash", requestHash)
                .setParameter("status", IdempotencyStatus.IN_PROGRESS.name())
                .setParameter("now", now)
                .executeUpdate();
        return inserted == 1;
    }

    public boolean tryReclaimStale(String key, Instant staleBefore, Instant now) {
        int updated = sessionFactory.getCurrentSession()
                .createMutationQuery("""
                        UPDATE IdempotencyKey k
                        SET k.updatedAt = :now
                        WHERE k.idempotencyKey = :key AND k.status = :status AND k.updatedAt < :staleBefore
                        """)
                .setParameter("key", key)
                .setParameter("status", IdempotencyStatus.IN_PROGRESS)
                .setParameter("staleBefore", staleBefore)
                .setParameter("now", now)
                .executeUpdate();
        return updated == 1;
    }

    public void markCompleted(String key, int responseStatus, String responseBody, Instant now) {
        sessionFactory.getCurrentSession()
                .createMutationQuery("""
                        UPDATE IdempotencyKey k
                        SET k.status = :status, k.responseStatus = :responseStatus, k.responseBody = :responseBody, k.updatedAt = :now
                        WHERE k.idempotencyKey = :key
                        """)
                .setParameter("status", IdempotencyStatus.COMPLETED)
                .setParameter("responseStatus", responseStatus)
                .setParameter("responseBody", responseBody)
                .setParameter("now", now)
                .setParameter("key", key)
                .executeUpdate();
    }

    public void deleteByKey(String key) {
        sessionFactory.getCurrentSession()
                .createMutationQuery("DELETE FROM IdempotencyKey k WHERE k.idempotencyKey = :key")
                .setParameter("key", key)
                .executeUpdate();
    }
}
