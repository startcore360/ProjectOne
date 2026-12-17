package com.edu360.api.config;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Minimal Keycloak OIDC discovery probe; never returns issuer details or response bodies.
 *
 * WHY the JDK HTTP client: Spring Boot 4 moved RestTemplateBuilder to a separate module, and this probe
 * needs nothing more than one GET with two-second timeouts. Using java.net.http keeps it free of
 * framework class moves.
 */
@Component
public class KeycloakReadinessProbe {
    private static final Duration TIMEOUT = Duration.ofSeconds(2);

    private final HttpClient client;
    private final URI discoveryUri;

    public KeycloakReadinessProbe(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri:}") String issuerUri) {
        this.client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
        String normalized = issuerUri == null ? "" : issuerUri.replaceAll("/+$", "");
        URI uri;
        try {
            uri = normalized.isBlank() ? null : URI.create(normalized + "/.well-known/openid-configuration");
        } catch (IllegalArgumentException ex) {
            uri = null;
        }
        this.discoveryUri = uri;
    }

    public boolean isAvailable() {
        if (discoveryUri == null) return false;
        try {
            HttpRequest request = HttpRequest.newBuilder(discoveryUri).timeout(TIMEOUT).GET().build();
            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            return response.statusCode() >= 200 && response.statusCode() < 300;
        } catch (IOException | IllegalArgumentException ex) {
            return false;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
