package com.edu360.api.config;

import java.net.URI;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

/** Minimal Keycloak OIDC discovery probe; never returns issuer details or response bodies. */
@Component
public class KeycloakReadinessProbe {
    private final RestTemplate restTemplate;
    private final URI discoveryUri;

    public KeycloakReadinessProbe(RestTemplateBuilder builder,
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri:}") String issuerUri) {
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(2))
                .setReadTimeout(Duration.ofSeconds(2))
                .build();
        String normalized = issuerUri == null ? "" : issuerUri.replaceAll("/+$", "");
        this.discoveryUri = normalized.isBlank() ? null
                : URI.create(normalized + "/.well-known/openid-configuration");
    }

    public boolean isAvailable() {
        if (discoveryUri == null) return false;
        try {
            ResponseEntity<String> response = restTemplate.getForEntity(discoveryUri, String.class);
            return response.getStatusCode().is2xxSuccessful();
        } catch (RestClientException | IllegalArgumentException ex) {
            return false;
        }
    }
}
