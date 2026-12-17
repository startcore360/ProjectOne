package com.edu360.api.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

/** F1: 401 carries the standard JSON body and no internal host name. */
class JsonAuthenticationEntryPointTest {
    @Test
    void answersWithJsonBodyAndBareChallenge() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/tenants/x/students");
        MockHttpServletResponse response = new MockHttpServletResponse();
        new JsonAuthenticationEntryPoint().commence(request, response,
                new InvalidBearerTokenException("Invalid issuer http://platform.edu360.local:8080/realms/x"));
        assertEquals(401, response.getStatus());
        assertEquals("Bearer", response.getHeader("WWW-Authenticate"));
        assertTrue(response.getContentType().startsWith("application/json"));
        String body = response.getContentAsString();
        assertTrue(body.contains("\"status\":401"));
        assertTrue(body.contains("\"error\""));
        assertTrue(body.contains("\"timestamp\""));
        assertFalse(body.contains("edu360.local"));
        assertFalse(response.getHeader("WWW-Authenticate").contains("edu360.local"));
    }
}
