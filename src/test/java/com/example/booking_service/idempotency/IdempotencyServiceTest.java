package com.example.booking_service.idempotency;

import com.example.booking_service.config.IdempotencyProperties;
import com.example.booking_service.entity.IdempotencyKey;
import com.example.booking_service.exception.IdempotencyConflictException;
import com.example.booking_service.exception.IdempotencyWaitTimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IdempotencyServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-15T12:00:00Z");

    private IdempotencyTransactionHelper transactionHelper;
    private IdempotencyService idempotencyService;

    @BeforeEach
    void setUp() {
        transactionHelper = mock(IdempotencyTransactionHelper.class);
        IdempotencyProperties properties = new IdempotencyProperties(500L, 10L, 60_000L);
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        idempotencyService = new IdempotencyService(transactionHelper, properties, fixedClock);
    }

    @Nested
    class AcquireOrWaitTests {

        @Test
        void acquiresKeyWhenNew() {
            when(transactionHelper.tryAcquire("key-1", "hash-a")).thenReturn(true);

            IdempotencyOutcome outcome = idempotencyService.acquireOrWait("key-1", "hash-a");

            assertThat(outcome.acquired()).isTrue();
        }

        @Test
        void replaysStoredResponseWhenCompletedWithSameHash() {
            IdempotencyKey completed = IdempotencyKey.inProgress("key-1", "hash-a", FIXED_NOW);
            completed.complete(201, "{\"id\":1}", FIXED_NOW);
            when(transactionHelper.tryAcquire("key-1", "hash-a")).thenReturn(false);
            when(transactionHelper.findExisting("key-1")).thenReturn(Optional.of(completed));

            IdempotencyOutcome outcome = idempotencyService.acquireOrWait("key-1", "hash-a");

            assertThat(outcome.acquired()).isFalse();
            assertThat(outcome.responseStatus()).isEqualTo(201);
            assertThat(outcome.responseBody()).isEqualTo("{\"id\":1}");
        }

        @Test
        void throwsConflictWhenHashDiffers() {
            IdempotencyKey existing = IdempotencyKey.inProgress("key-1", "hash-a", FIXED_NOW);
            when(transactionHelper.tryAcquire("key-1", "hash-b")).thenReturn(false);
            when(transactionHelper.findExisting("key-1")).thenReturn(Optional.of(existing));

            assertThatThrownBy(() -> idempotencyService.acquireOrWait("key-1", "hash-b"))
                    .isInstanceOf(IdempotencyConflictException.class);
        }

        @Test
        void waitsForInProgressRecordUntilCompleted() {
            IdempotencyKey inProgress = IdempotencyKey.inProgress("key-1", "hash-a", FIXED_NOW);
            IdempotencyKey completed = IdempotencyKey.inProgress("key-1", "hash-a", FIXED_NOW);
            completed.complete(200, "{\"status\":\"CANCELLED\"}", FIXED_NOW);
            when(transactionHelper.tryAcquire("key-1", "hash-a")).thenReturn(false);
            when(transactionHelper.findExisting("key-1"))
                    .thenReturn(Optional.of(inProgress))
                    .thenReturn(Optional.of(completed));

            IdempotencyOutcome outcome = idempotencyService.acquireOrWait("key-1", "hash-a");

            assertThat(outcome.acquired()).isFalse();
            assertThat(outcome.responseStatus()).isEqualTo(200);
            assertThat(outcome.responseBody()).isEqualTo("{\"status\":\"CANCELLED\"}");
        }

        @Test
        void throwsTimeoutWhenWaitWindowExpires() {
            IdempotencyService zeroTimeoutService = new IdempotencyService(
                    transactionHelper,
                    new IdempotencyProperties(0L, 5L, 60_000L),
                    Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
            );
            IdempotencyKey inProgress = IdempotencyKey.inProgress("key-1", "hash-a", FIXED_NOW);
            when(transactionHelper.tryAcquire("key-1", "hash-a")).thenReturn(false);
            when(transactionHelper.findExisting("key-1")).thenReturn(Optional.of(inProgress));

            assertThatThrownBy(() -> zeroTimeoutService.acquireOrWait("key-1", "hash-a"))
                    .isInstanceOf(IdempotencyWaitTimeoutException.class);
        }
    }
}
