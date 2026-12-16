package com.example.booking_service.idempotency;

import com.example.booking_service.config.IdempotencyProperties;
import com.example.booking_service.entity.IdempotencyKey;
import com.example.booking_service.exception.IdempotencyConflictException;
import com.example.booking_service.exception.IdempotencyWaitTimeoutException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

@Service
public class IdempotencyService {

    private final IdempotencyTransactionHelper transactionHelper;
    private final IdempotencyProperties properties;
    private final Clock clock;

    public IdempotencyService(
            IdempotencyTransactionHelper transactionHelper,
            IdempotencyProperties properties,
            Clock clock
    ) {
        this.transactionHelper = transactionHelper;
        this.properties = properties;
        this.clock = clock;
    }

    public IdempotencyOutcome acquireOrWait(String key, String requestHash) {
        Instant deadline = clock.instant().plusMillis(properties.waitTimeoutMs());
        while (true) {
            if (transactionHelper.tryAcquire(key, requestHash)) {
                return IdempotencyOutcome.acquiredOutcome();
            }
            Optional<IdempotencyOutcome> resolved = evaluateExistingRecord(key, requestHash);
            if (resolved.isPresent()) {
                return resolved.get();
            }
            waitBeforeRetry(key, deadline);
        }
    }

    public void complete(String key, int responseStatus, String responseBody) {
        transactionHelper.markCompleted(key, responseStatus, responseBody);
    }

    public void release(String key) {
        transactionHelper.releaseInProgress(key);
    }

    private Optional<IdempotencyOutcome> evaluateExistingRecord(String key, String requestHash) {
        Optional<IdempotencyKey> existingOptional = transactionHelper.findExisting(key);
        if (existingOptional.isEmpty()) {
            return Optional.empty();
        }
        IdempotencyKey existing = existingOptional.get();
        if (!existing.hasSameRequestHash(requestHash)) {
            throw new IdempotencyConflictException(
                    "Idempotency-Key '" + key + "' was already used with a different request payload"
            );
        }
        if (existing.isCompleted()) {
            return Optional.of(IdempotencyOutcome.replayedOutcome(
                    existing.getResponseStatus(),
                    existing.getResponseBody()
            ));
        }
        return tryReclaimIfStale(existing, key);
    }

    private Optional<IdempotencyOutcome> tryReclaimIfStale(IdempotencyKey existing, String key) {
        if (!existing.isStaleAt(clock.instant(), properties.lockTimeoutMs())) {
            return Optional.empty();
        }
        boolean reclaimed = transactionHelper.tryReclaimStale(key, properties.lockTimeoutMs());
        return reclaimed ? Optional.of(IdempotencyOutcome.acquiredOutcome()) : Optional.empty();
    }

    private void waitBeforeRetry(String key, Instant deadline) {
        if (!clock.instant().isBefore(deadline)) {
            throw new IdempotencyWaitTimeoutException(
                    "Timed out waiting for in-progress request with Idempotency-Key '" + key + "'"
            );
        }
        sleepPollInterval();
    }

    private void sleepPollInterval() {
        try {
            Thread.sleep(properties.pollIntervalMs());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IdempotencyWaitTimeoutException("Interrupted while waiting for idempotent request completion");
        }
    }
}
