package com.example.booking_service.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

@Entity
@Table(name = "bookings")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    @Column(name = "total_amount", nullable = false)
    private Long totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private BookingStatus status;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "booking_seats",
            joinColumns = @JoinColumn(name = "booking_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "seat_id", nullable = false)
    )
    private Set<Seat> seats = new LinkedHashSet<>();

    protected Booking() {
    }

    public static Booking createPending(NewBookingParameters parameters) {
        Booking booking = new Booking();
        booking.event = parameters.event();
        booking.totalAmount = parameters.totalAmount();
        booking.status = BookingStatus.PENDING;
        booking.expiresAt = parameters.expiresAt();
        booking.createdAt = parameters.createdAt();
        booking.updatedAt = parameters.createdAt();
        return booking;
    }

    public boolean isPending() {
        return status == BookingStatus.PENDING;
    }

    public boolean isExpiredAt(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public void confirm(Instant now) {
        requirePending();
        this.status = BookingStatus.CONFIRMED;
        this.updatedAt = now;
    }

    public void cancel(Instant now) {
        requirePending();
        this.status = BookingStatus.CANCELLED;
        this.updatedAt = now;
    }

    public void expire(Instant now) {
        requirePending();
        this.status = BookingStatus.EXPIRED;
        this.updatedAt = now;
    }

    public void addSeats(Collection<Seat> newSeats) {
        this.seats.addAll(newSeats);
    }

    public Set<Seat> getSeats() {
        return Collections.unmodifiableSet(seats);
    }

    public Long getId() {
        return id;
    }

    public Long getEventId() {
        return event.getId();
    }

    public Long getTotalAmount() {
        return totalAmount;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    private void requirePending() {
        if (!isPending()) {
            throw new IllegalStateException("Expected PENDING booking, current status: " + status);
        }
    }
}
