package com.edu360.api.config;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Emits route-template request telemetry only. Never logs raw paths, query strings, bodies,
 * account names, addresses, tenant IDs, headers, or response content.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RequestTelemetryFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(RequestTelemetryFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long started = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long durationMs = (System.nanoTime() - started) / 1_000_000;
            Object matched = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            String route = matched instanceof String pattern ? pattern : "unmatched";
            int status = response.getStatus();
            String event = status >= 500 ? "http_error" : "http_request";
            String level = status >= 500 ? "ERROR" : status >= 400 ? "WARN" : "INFO";
            String line = "event=" + event + " method=" + request.getMethod()
                    + " route=" + route + " status=" + status + " duration_ms=" + durationMs;
            if (status >= 500) log.error(line);
            else if (status >= 400) log.warn(line);
            else log.info(line);
        }
    }
}
