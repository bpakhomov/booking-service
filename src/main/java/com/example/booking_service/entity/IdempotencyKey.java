package com.example.booking_service.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "idempotency_keys")
public class IdempotencyKey {

    @Id
    @Column(name = "idempotency_key", length = 128, nullable = false)
    private String idempotencyKey;

    @Column(name = "request_hash", length = 64, nullable = false)
    private String requestHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private IdempotencyStatus status;

    @Column(name = "response_status")
    private Integer responseStatus;

    @Column(name = "response_body", columnDefinition = "text")
    private String responseBody;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected IdempotencyKey() {
    }

    public static IdempotencyKey inProgress(String key, String requestHash, Instant now) {
        IdempotencyKey record = new IdempotencyKey();
        record.idempotencyKey = key;
        record.requestHash = requestHash;
        record.status = IdempotencyStatus.IN_PROGRESS;
        record.createdAt = now;
        record.updatedAt = now;
        return record;
    }

    public boolean isCompleted() {
        return status == IdempotencyStatus.COMPLETED;
    }

    public boolean hasSameRequestHash(String candidateHash) {
        return requestHash.equals(candidateHash);
    }

    public boolean isStaleAt(Instant now, long lockTimeoutMs) {
        return !isCompleted() && updatedAt.plusMillis(lockTimeoutMs).isBefore(now);
    }

    public void complete(int httpStatus, String body, Instant now) {
        this.status = IdempotencyStatus.COMPLETED;
        this.responseStatus = httpStatus;
        this.responseBody = body;
        this.updatedAt = now;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public IdempotencyStatus getStatus() {
        return status;
    }

    public Integer getResponseStatus() {
        return responseStatus;
    }

    public String getResponseBody() {
        return responseBody;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public enum IdempotencyStatus {
        IN_PROGRESS,
        COMPLETED
    }
}
