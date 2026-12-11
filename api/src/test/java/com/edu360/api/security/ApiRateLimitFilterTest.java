package com.edu360.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;

/** SEC-V4-12 / D5 RATE_LIMITED: the general API request limit. */
class ApiRateLimitFilterTest {

    private static final UUID TENANT = UUID.randomUUID();
    private final AtomicLong now = new AtomicLong(1_000_000L);
    // window 60s; user 3 reads / 2 writes; anonymous 2 reads / 1 write; at most 50 tracked keys
    private final ApiRateLimitFilter filter = new ApiRateLimitFilter(
            new ApiRateLimitFilter.Limits(true, 60, 3, 2, 2, 1, 50), now::get);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private static void signIn(UUID userId) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new TenantPrincipal(TENANT, userId, UserType.STAFF, "Asha", false), null, List.of()));
    }

    private MockHttpServletResponse call(String method, String path, String remoteAddr) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRemoteAddr(remoteAddr);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    private MockHttpServletResponse get(String remoteAddr) throws Exception {
        return call("GET", "/api/tenants/" + TENANT + "/notices", remoteAddr);
    }

    @Test
    void aSignedInUserIsLimitedPerAccountWith429AndRetryAfter() throws Exception {
        signIn(UUID.randomUUID());
        for (int i = 0; i < 3; i++) assertThat(get("203.0.113.5").getStatus()).isEqualTo(200);

        now.addAndGet(20_000);
        MockHttpServletResponse blocked = get("203.0.113.5");
        assertThat(blocked.getStatus()).isEqualTo(429);
        assertThat(blocked.getHeader("Retry-After")).isEqualTo("40");
        assertThat(blocked.getContentAsString())
                .contains("\"code\":\"RATE_LIMITED\"")
                .contains("\"retryAfterSeconds\":40")
                .contains("\"status\":429");
    }

    @Test
    void twoUsersDoNotShareALimitEvenFromTheSameAddress() throws Exception {
        signIn(UUID.randomUUID());
        for (int i = 0; i < 3; i++) get("203.0.113.5");
        assertThat(get("203.0.113.5").getStatus()).isEqualTo(429);

        signIn(UUID.randomUUID());
        assertThat(get("203.0.113.5").getStatus()).isEqualTo(200);
    }

    @Test
    void writesHaveTheirOwnLowerLimit() throws Exception {
        signIn(UUID.randomUUID());
        String path = "/api/tenants/" + TENANT + "/notices";
        assertThat(call("POST", path, "203.0.113.5").getStatus()).isEqualTo(200);
        assertThat(call("PUT", path, "203.0.113.5").getStatus()).isEqualTo(200);
        assertThat(call("DELETE", path, "203.0.113.5").getStatus()).isEqualTo(429);
        assertThat(get("203.0.113.5").getStatus()).isEqualTo(200);
    }

    @Test
    void anonymousCallersAreLimitedPerAddress() throws Exception {
        assertThat(call("POST", "/api/auth/login", "203.0.113.5").getStatus()).isEqualTo(200);
        assertThat(call("POST", "/api/auth/login", "203.0.113.5").getStatus()).isEqualTo(429);
        assertThat(call("POST", "/api/auth/login", "198.51.100.7").getStatus()).isEqualTo(200);
    }

    @Test
    void theCountResetsWhenTheWindowEnds() throws Exception {
        signIn(UUID.randomUUID());
        for (int i = 0; i < 3; i++) get("203.0.113.5");
        assertThat(get("203.0.113.5").getStatus()).isEqualTo(429);

        now.addAndGet(60_000);
        assertThat(get("203.0.113.5").getStatus()).isEqualTo(200);
    }

    @Test
    void systemPathsAndNonApiPathsAreNeverLimited() throws Exception {
        for (int i = 0; i < 10; i++) {
            assertThat(call("POST", "/api/webhooks/payments/stripe", "203.0.113.5").getStatus()).isEqualTo(200);
            assertThat(call("GET", "/api/ws", "203.0.113.5").getStatus()).isEqualTo(200);
            assertThat(call("GET", "/health/up", "203.0.113.5").getStatus()).isEqualTo(200);
            assertThat(call("OPTIONS", "/api/auth/login", "203.0.113.5").getStatus()).isEqualTo(200);
        }
    }

    @Test
    void forwardedForIsTrustedOnlyFromALocalOrPrivateProxy() {
        MockHttpServletRequest viaProxy = new MockHttpServletRequest("GET", "/api/x");
        viaProxy.setRemoteAddr("127.0.0.1");
        viaProxy.addHeader("X-Forwarded-For", "203.0.113.5, 10.0.0.2");
        assertThat(ApiRateLimitFilter.clientIp(viaProxy)).isEqualTo("203.0.113.5");

        MockHttpServletRequest spoofed = new MockHttpServletRequest("GET", "/api/x");
        spoofed.setRemoteAddr("198.51.100.7");
        spoofed.addHeader("X-Forwarded-For", "1.2.3.4");
        assertThat(ApiRateLimitFilter.clientIp(spoofed)).isEqualTo("198.51.100.7");

        MockHttpServletRequest prepended = new MockHttpServletRequest("GET", "/api/x");
        prepended.setRemoteAddr("127.0.0.1");
        prepended.addHeader("X-Forwarded-For", "1.2.3.4, 203.0.113.5");
        assertThat(ApiRateLimitFilter.clientIp(prepended)).isEqualTo("203.0.113.5");

        MockHttpServletRequest garbage = new MockHttpServletRequest("GET", "/api/x");
        garbage.setRemoteAddr("127.0.0.1");
        garbage.addHeader("X-Forwarded-For", "evil.example.com");
        assertThat(ApiRateLimitFilter.clientIp(garbage)).isEqualTo("127.0.0.1");
    }

    @Test
    void expiredCountersAreRemovedAndTheTableNeverGrowsPastItsCap() throws Exception {
        for (int i = 0; i < 80; i++) call("GET", "/api/x", "203.0.113." + i);
        assertThat(filter.trackedKeys()).isLessThanOrEqualTo(50);

        now.addAndGet(60_000);
        filter.removeExpired();
        assertThat(filter.trackedKeys()).isZero();
    }

    @Test
    void turnedOffMeansNothingIsLimited() throws Exception {
        ApiRateLimitFilter off = new ApiRateLimitFilter(
                new ApiRateLimitFilter.Limits(false, 60, 1, 1, 1, 1, 50), now::get);
        for (int i = 0; i < 5; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/x");
            off.doFilter(request, response, new MockFilterChain());
            assertThat(response.getStatus()).isEqualTo(200);
        }
    }
}
