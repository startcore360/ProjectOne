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

    /** A school shares one address and corrects import files many times: these numbers must not lock it out. */
    @Test
    void usesTheAgreedLimitsForEachKindOfRequest() {
        Map<String, Integer> limits = new java.util.HashMap<>();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        org.mockito.Mockito.doAnswer(call -> {
            limits.put(call.getArgument(2), call.getArgument(5));
            return Map.of("allowed", true, "remaining", 1, "retry_after_seconds", 30);
        }).when(jdbc).queryForMap(anyString(), any(Object[].class));
        RateLimitService service = new RateLimitService(jdbc);
        java.util.UUID tenant = java.util.UUID.randomUUID();
        java.util.UUID account = java.util.UUID.randomUUID();

        service.checkLogin("staff@example.test", "tenant.edu360.test", "192.0.2.10");
        service.checkPasswordReset(tenant, account, "192.0.2.10");
        service.checkFileUpload(tenant, account, "192.0.2.10");
        service.checkBulkImport(tenant, account, "192.0.2.10");
        service.checkMessageDispatch(tenant, account, "192.0.2.10");
        service.checkPublicCertificate("tenant.edu360.test", "192.0.2.10");

        assertEquals(Map.ofEntries(
                Map.entry("LOGIN_ACCOUNT", 20), Map.entry("LOGIN_ADDRESS", 300),
                Map.entry("PASSWORD_RESET_ACCOUNT", 5), Map.entry("PASSWORD_RESET_ADDRESS", 200),
                Map.entry("FILE_UPLOAD_ACCOUNT", 30), Map.entry("FILE_UPLOAD_ADDRESS", 300),
                Map.entry("BULK_IMPORT_ACCOUNT", 30), Map.entry("BULK_IMPORT_ADDRESS", 100),
                Map.entry("MESSAGE_DISPATCH_ACCOUNT", 10), Map.entry("MESSAGE_DISPATCH_ADDRESS", 100),
                Map.entry("PUBLIC_CERTIFICATE", 20)), limits);
    }
}
