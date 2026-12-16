package com.example.booking_service.idempotency;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class RequestHashCalculatorTest {

    private RequestHashCalculator calculator;

    @BeforeEach
    void setUp() {
        calculator = new RequestHashCalculator();
    }

    @Test
    void producesDeterministicSha256HexHash() {
        byte[] body = "{\"eventId\":1,\"seatIds\":[1,2]}".getBytes(StandardCharsets.UTF_8);

        String firstHash = calculator.calculate("POST", "/bookings", body);
        String secondHash = calculator.calculate("POST", "/bookings", body);

        assertThat(firstHash).hasSize(64).isEqualTo(secondHash);
    }

    @Test
    void producesDifferentHashesForDifferentPathsOrBodies() {
        byte[] bodyOne = "{\"eventId\":1,\"seatIds\":[1]}".getBytes(StandardCharsets.UTF_8);
        byte[] bodyTwo = "{\"eventId\":1,\"seatIds\":[2]}".getBytes(StandardCharsets.UTF_8);

        String hashOne = calculator.calculate("POST", "/bookings", bodyOne);
        String hashTwo = calculator.calculate("POST", "/bookings", bodyTwo);
        String cancelHash = calculator.calculate("POST", "/bookings/1/cancel", bodyOne);

        assertThat(hashOne).isNotEqualTo(hashTwo);
        assertThat(hashOne).isNotEqualTo(cancelHash);
    }
}
