package com.edu360.api.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Builds {@link ApiRateLimitFilter} from configuration (app.rate-limit.api.*). The numbers are a proposal until
 * OD-77 is decided. The filter runs only inside the Spring Security chain (see SecurityConfig), after the
 * bearer token is checked; its plain-servlet registration is turned off so it never runs twice or before
 * the caller is known.
 */
@Configuration
public class ApiRateLimitConfig {

    @Bean
    public ApiRateLimitFilter apiRateLimitFilter(
            @Value("${app.rate-limit.api.enabled:true}") boolean enabled,
            @Value("${app.rate-limit.api.window-seconds:60}") int windowSeconds,
            @Value("${app.rate-limit.api.user-reads:300}") int userReads,
            @Value("${app.rate-limit.api.user-writes:60}") int userWrites,
            @Value("${app.rate-limit.api.anonymous-reads:60}") int anonymousReads,
            @Value("${app.rate-limit.api.anonymous-writes:20}") int anonymousWrites,
            @Value("${app.rate-limit.api.max-tracked-keys:100000}") int maxTrackedKeys) {
        if (windowSeconds < 1 || userReads < 1 || userWrites < 1 || anonymousReads < 1 || anonymousWrites < 1
                || maxTrackedKeys < 1) {
            throw new IllegalStateException("app.rate-limit.api.* values must all be 1 or more.");
        }
        return new ApiRateLimitFilter(new ApiRateLimitFilter.Limits(enabled, windowSeconds, userReads, userWrites,
                anonymousReads, anonymousWrites, maxTrackedKeys));
    }

    @Bean
    public FilterRegistrationBean<ApiRateLimitFilter> apiRateLimitServletRegistration(ApiRateLimitFilter filter) {
        FilterRegistrationBean<ApiRateLimitFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}
