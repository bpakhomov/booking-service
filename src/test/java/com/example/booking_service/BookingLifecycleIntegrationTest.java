package com.example.booking_service;

import com.example.booking_service.dto.BookingResponse;
import com.example.booking_service.idempotency.IdempotencyFilter;
import com.example.booking_service.service.BookingExpirationScheduler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BookingLifecycleIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    private BookingExpirationScheduler expirationScheduler;

    @Test
    void returnsEventSeatsAndHandlesBookingCreationAndCancellation() throws Exception {
        mockMvc.perform(get("/events/1/seats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(10))
                .andExpect(jsonPath("$[0].status").value("AVAILABLE"));

        String createdJson = mockMvc.perform(post("/bookings")
                        .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, "create-cancel-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventId\":1,\"seatIds\":[1,2]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.totalAmount").value(3000))
                .andReturn()
                .getResponse()
                .getContentAsString();
        BookingResponse created = jsonMapper.readValue(createdJson, BookingResponse.class);

        mockMvc.perform(get("/bookings/" + created.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));

        mockMvc.perform(post("/bookings/" + created.id() + "/cancel")
                        .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, "cancel-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(get("/events/1/seats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("AVAILABLE"))
                .andExpect(jsonPath("$[1].status").value("AVAILABLE"));
    }

    @Test
    void handlesFailedPaymentSucceededPaymentAndDuplicatePaymentNotification() throws Exception {
        BookingResponse created = createBooking("pay-flow-create", "[5,6]");

        mockMvc.perform(post("/internal/bookings/" + created.id() + "/payment-result")
                        .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, "cb-fail-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentId\":501,\"status\":\"FAILED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("PENDING"))
                .andExpect(jsonPath("$.outcome").value("IGNORED"));

        mockMvc.perform(post("/internal/bookings/" + created.id() + "/payment-result")
                        .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, "cb-ok-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentId\":502,\"status\":\"SUCCEEDED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.outcome").value("CONFIRMED"));

        mockMvc.perform(post("/internal/bookings/" + created.id() + "/payment-result")
                        .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, "cb-ok-duplicate-different-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentId\":502,\"status\":\"SUCCEEDED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.outcome").value("CONFIRMED"));

        String seatStatus = jdbcTemplate.queryForObject("SELECT status FROM seats WHERE id = 5", String.class);
        assertThat(seatStatus).isEqualTo("SOLD");
    }

    @Test
    void expiresOverdueBookingsAndReturnsRefundRequiredForLateSucceededPayment() throws Exception {
        BookingResponse created = createBooking("expire-flow-create", "[7]");

        jdbcTemplate.update(
                "UPDATE bookings SET expires_at = NOW() - INTERVAL '1 minute' WHERE id = ?",
                created.id()
        );
        expirationScheduler.releaseExpiredBookings();

        mockMvc.perform(get("/bookings/" + created.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXPIRED"));

        String seatStatus = jdbcTemplate.queryForObject("SELECT status FROM seats WHERE id = 7", String.class);
        assertThat(seatStatus).isEqualTo("AVAILABLE");

        mockMvc.perform(post("/internal/bookings/" + created.id() + "/payment-result")
                        .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, "cb-late-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentId\":601,\"status\":\"SUCCEEDED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingStatus").value("EXPIRED"))
                .andExpect(jsonPath("$.outcome").value("REFUND_REQUIRED"));
    }

    private BookingResponse createBooking(String idempotencyKey, String seatIdsArrayJson) throws Exception {
        String body = mockMvc.perform(post("/bookings")
                        .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventId\":1,\"seatIds\":" + seatIdsArrayJson + "}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return jsonMapper.readValue(body, BookingResponse.class);
    }
}
