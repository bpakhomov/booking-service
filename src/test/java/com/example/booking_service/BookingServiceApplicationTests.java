package com.example.booking_service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BookingServiceApplicationTests extends AbstractPostgresIntegrationTest {

    @Test
    void contextLoadsAndLiquibaseSeedDataIsPresent() {
        Integer seatCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM seats", Integer.class);
        Integer eventCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM events", Integer.class);

        assertThat(seatCount).isEqualTo(15);
        assertThat(eventCount).isEqualTo(2);
    }
}
