package com.example.booking_service.exception;

public class IdempotencyWaitTimeoutException extends RuntimeException {

    public IdempotencyWaitTimeoutException(String message) {
        super(message);
    }
}
