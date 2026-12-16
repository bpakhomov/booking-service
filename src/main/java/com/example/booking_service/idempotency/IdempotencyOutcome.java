package com.example.booking_service.idempotency;

public record IdempotencyOutcome(
        boolean acquired,
        Integer responseStatus,
        String responseBody
) {

    public static IdempotencyOutcome acquiredOutcome() {
        return new IdempotencyOutcome(true, null, null);
    }

    public static IdempotencyOutcome replayedOutcome(int responseStatus, String responseBody) {
        return new IdempotencyOutcome(false, responseStatus, responseBody);
    }
}
