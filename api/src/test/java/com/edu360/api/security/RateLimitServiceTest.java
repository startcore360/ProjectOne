package com.edu360.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.exception.ApiException;

class RateLimitServiceTest {
    @Test
    void allowsRequestsInsideConfiguredWindow() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        doReturn(Map.of("allowed", true, "remaining", 1, "retry_after_seconds", 30))
                .when(jdbc).queryForMap(anyString(), any(Object[].class));

        new RateLimitService(jdbc).checkLogin("staff@example.test", "tenant.edu360.test", "192.0.2.10");
    }

    @Test
    void consumesBothAccountAndAddressBucketsEvenWhenTheFirstLimitIsExceeded() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        doReturn(
                Map.of("allowed", false, "remaining", 0, "retry_after_seconds", 120),
                Map.of("allowed", true, "remaining", 4, "retry_after_seconds", 120))
                .when(jdbc).queryForMap(anyString(), any(Object[].class));

        assertThrows(ApiException.class,
                () -> new RateLimitService(jdbc).checkLogin("staff@example.test", "tenant.edu360.test", "192.0.2.10"));
        verify(jdbc, times(2)).queryForMap(anyString(), any(Object[].class));
    }

    @Test
    void blocksLoginWhenAccountOrAddressBoundaryIsExceededWithFriendly429() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        doReturn(
                Map.of("allowed", true, "remaining", 0, "retry_after_seconds", 120),
                Map.of("allowed", false, "remaining", 0, "retry_after_seconds", 120))
                .when(jdbc).queryForMap(anyString(), any(Object[].class));

        ApiException error = assertThrows(ApiException.class,
                () -> new RateLimitService(jdbc).checkLogin("staff@example.test", "tenant.edu360.test", "192.0.2.10"));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, error.getStatus());
        assertEquals("RATE_LIMITED", error.getErrorCode());
        assertTrue(error.getMessage().contains("Wait 15 minutes"));
        assertTrue(error.getMessage().contains("contact your institution Admin"));
    }
}
