package com.example.booking_service;

import com.example.booking_service.idempotency.IdempotencyFilter;
import com.example.booking_service.idempotency.RequestHashCalculator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BookingIdempotencyIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private RequestHashCalculator hashCalculator;

    @Test
    void returnsBadRequestWhenIdempotencyKeyHeaderIsMissing() throws Exception {
        mockMvc.perform(post("/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventId\":1,\"seatIds\":[1]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void replaysSameResponseAndRejectsDifferentPayloadWithConflict() throws Exception {
        String payload = "{\"eventId\":1,\"seatIds\":[8]}";
        String firstBody = mockMvc.perform(post("/bookings")
                        .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, "idem-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String replayedBody = mockMvc.perform(post("/bookings")
                        .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, "idem-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(replayedBody).isEqualTo(firstBody);

        mockMvc.perform(post("/bookings")
                        .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, "idem-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventId\":1,\"seatIds\":[9]}"))
                .andExpect(status().isConflict());
    }

    @Test
    void waitsForInProgressIdempotentRequestAndReturnsCompletedResponse() throws Exception {
        String key = "in-flight-key-1";
        String payload = "{\"eventId\":1,\"seatIds\":[10]}";
        String expectedResponse = "{\"id\":777,\"status\":\"PENDING\"}";
        String requestHash = hashCalculator.calculate("POST", "/bookings", payload.getBytes(StandardCharsets.UTF_8));

        jdbcTemplate.update(
                """
                INSERT INTO idempotency_keys (idempotency_key, request_hash, status, created_at, updated_at)
                VALUES (?, ?, 'IN_PROGRESS', NOW(), NOW())
                """,
                key, requestHash
        );

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<String> waitingRequest = executor.submit(() -> mockMvc.perform(post("/bookings")
                        .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString());

        Thread.sleep(120);
        jdbcTemplate.update(
                """
                UPDATE idempotency_keys
                SET status = 'COMPLETED', response_status = 201, response_body = ?, updated_at = NOW()
                WHERE idempotency_key = ?
                """,
                expectedResponse, key
        );

        String responseBody = waitingRequest.get(5, TimeUnit.SECONDS);
        executor.shutdownNow();

        assertThat(responseBody).isEqualTo(expectedResponse);
    }
}
