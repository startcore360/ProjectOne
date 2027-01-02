package com.edu360.api.config;

import java.io.IOException;
import java.time.LocalDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * WHAT: answers a missing or invalid bearer token with 401 and the standard JSON error body
 * {timestamp, status, code, error, message, path}.
 * WHY: the default entry point returned an empty body and a WWW-Authenticate header whose description
 * could carry an internal host name. The reason is logged server-side only; the client gets a fixed
 * message and a bare "Bearer" challenge. The frontend refresh interceptor reads only the status code.
 */
public class JsonAuthenticationEntryPoint implements AuthenticationEntryPoint {
    private static final Logger log = LoggerFactory.getLogger(JsonAuthenticationEntryPoint.class);
    static final String MESSAGE = "Authentication is required. Sign in again.";

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException authException) throws IOException {
        log.debug("401 for {}: {}", request.getRequestURI(), authException.getMessage());
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setHeader("WWW-Authenticate", "Bearer");
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        String path = request.getRequestURI().replace("\\", "\\\\").replace("\"", "\\\"");
        response.getWriter().write("{\"timestamp\":\"" + LocalDateTime.now() + "\",\"status\":401,"
                + "\"code\":\"UNAUTHORIZED\",\"error\":\"" + MESSAGE + "\",\"message\":\"" + MESSAGE
                + "\",\"path\":\"" + path + "\"}");
    }
}
