package com.example.booking_service.idempotency;

import com.example.booking_service.dao.IdempotencyKeyDao;
import com.example.booking_service.entity.IdempotencyKey;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

@Component
public class IdempotencyTransactionHelper {

    private final IdempotencyKeyDao idempotencyKeyDao;
    private final Clock clock;

    public IdempotencyTransactionHelper(IdempotencyKeyDao idempotencyKeyDao, Clock clock) {
        this.idempotencyKeyDao = idempotencyKeyDao;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean tryAcquire(String key, String requestHash) {
        return idempotencyKeyDao.tryInsertInProgress(key, requestHash, clock.instant());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<IdempotencyKey> findExisting(String key) {
        return idempotencyKeyDao.findByKey(key);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean tryReclaimStale(String key, long lockTimeoutMs) {
        Instant now = clock.instant();
        Instant staleBefore = now.minusMillis(lockTimeoutMs);
        return idempotencyKeyDao.tryReclaimStale(key, staleBefore, now);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markCompleted(String key, int responseStatus, String responseBody) {
        idempotencyKeyDao.markCompleted(key, responseStatus, responseBody, clock.instant());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void releaseInProgress(String key) {
        idempotencyKeyDao.deleteByKey(key);
    }
}
