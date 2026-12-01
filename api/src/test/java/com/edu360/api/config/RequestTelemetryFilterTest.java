package com.edu360.api.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.web.servlet.HandlerMapping;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

class RequestTelemetryFilterTest {
    @Test
    void logsRouteTemplateWithoutRawTenantIdentifierOrQueryString() throws Exception {
        Logger logger = (Logger) org.slf4j.LoggerFactory.getLogger(RequestTelemetryFilter.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            MockHttpServletRequest request = new MockHttpServletRequest("GET",
                    "/v1/tenants/secret-tenant-id/dashboard/summary");
            request.setQueryString("studentName=private-person");
            request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,
                    "/v1/tenants/{tenantId}/dashboard/summary");
            MockHttpServletResponse response = new MockHttpServletResponse();

            new RequestTelemetryFilter().doFilter(request, response, new MockFilterChain());

            String message = appender.list.stream().map(ILoggingEvent::getFormattedMessage)
                    .reduce("", (a, b) -> a + b);
            assertTrue(message.contains("route=/v1/tenants/{tenantId}/dashboard/summary"));
            assertFalse(message.contains("secret-tenant-id"));
            assertFalse(message.contains("private-person"));
            assertFalse(message.contains("studentName"));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void marksServerFailuresAsHttpErrors() throws Exception {
        Logger logger = (Logger) org.slf4j.LoggerFactory.getLogger(RequestTelemetryFilter.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/health/up");
            request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/health/up");
            MockHttpServletResponse response = new MockHttpServletResponse();
            response.setStatus(503);

            new RequestTelemetryFilter().doFilter(request, response, new MockFilterChain());

            assertTrue(appender.list.stream().map(ILoggingEvent::getFormattedMessage)
                    .anyMatch(message -> message.contains("event=http_error") && message.contains("status=503")));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
