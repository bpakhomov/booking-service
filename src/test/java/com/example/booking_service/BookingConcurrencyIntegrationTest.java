package com.example.booking_service;

import com.example.booking_service.idempotency.IdempotencyFilter;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BookingConcurrencyIntegrationTest extends AbstractPostgresIntegrationTest {

    @Test
    void allowsOnlyOneBookingForOverlappingSeatsUnderConcurrentRequestsWithoutDeadlock() throws Exception {
        int concurrentRequests = 10;
        CountDownLatch readyLatch = new CountDownLatch(concurrentRequests);
        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(concurrentRequests);

        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < concurrentRequests; i++) {
            String payload = (i % 2 == 0)
                    ? "{\"eventId\":1,\"seatIds\":[1,2]}"
                    : "{\"eventId\":1,\"seatIds\":[2,1]}";
            Callable<Integer> task = () -> {
                readyLatch.countDown();
                startLatch.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(post("/bookings")
                                .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, UUID.randomUUID().toString())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            };
            futures.add(executor.submit(task));
        }

        assertThat(readyLatch.await(5, TimeUnit.SECONDS)).isTrue();
        startLatch.countDown();

        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> future : futures) {
            statuses.add(future.get(15, TimeUnit.SECONDS));
        }
        executor.shutdownNow();

        assertThat(statuses.stream().filter(code -> code == 201).count()).isEqualTo(1);
        assertThat(statuses.stream().filter(code -> code == 409).count()).isEqualTo(concurrentRequests - 1);
        Integer bookingsCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM bookings", Integer.class);
        assertThat(bookingsCount).isEqualTo(1);
    }

    @Test
    void leavesOtherRequestedSeatsAvailableWhenOneSeatIsAlreadyReserved() throws Exception {
        mockMvc.perform(post("/bookings")
                        .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, "reserve-seat-3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventId\":1,\"seatIds\":[3]}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/bookings")
                        .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, "reserve-seats-3-4")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventId\":1,\"seatIds\":[3,4]}"))
                .andExpect(status().isConflict());

        String seatFourStatus = jdbcTemplate.queryForObject(
                "SELECT status FROM seats WHERE id = 4", String.class
        );
        assertThat(seatFourStatus).isEqualTo("AVAILABLE");

        mockMvc.perform(post("/bookings")
                        .header(IdempotencyFilter.IDEMPOTENCY_KEY_HEADER, "reserve-seat-4")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventId\":1,\"seatIds\":[4]}"))
                .andExpect(status().isCreated());
    }
}
