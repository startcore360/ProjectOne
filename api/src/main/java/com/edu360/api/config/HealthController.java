package com.edu360.api.config;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.files.FileStorage;

/**
 * Public liveness exposes only process state. Dependency readiness is restricted to
 * authenticated platform staff and returns status names only, never hostnames or exceptions.
 */
@RestController
public class HealthController {
    private final JdbcTemplate jdbc;
    private final KeycloakReadinessProbe keycloak;
    private final FileStorage storage;

    public HealthController(JdbcTemplate jdbc, KeycloakReadinessProbe keycloak, FileStorage storage) {
        this.jdbc = jdbc;
        this.keycloak = keycloak;
        this.storage = storage;
    }

    @GetMapping("/health/up")
    public Map<String, String> up() {
        return Map.of("status", "UP");
    }

    @GetMapping("/v1/platform/health/readiness")
    public ResponseEntity<Map<String, Object>> readiness(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof PlatformPrincipal)) {
            throw new AccessDeniedException("Platform staff access is required to view dependency readiness.");
        }

        boolean databaseUp = databaseAvailable();
        boolean keycloakUp = keycloak.isAvailable();
        boolean storageUp = storageAvailable();
        boolean ready = databaseUp && keycloakUp && storageUp;

        Map<String, Object> body = Map.of(
                "status", ready ? "READY" : "NOT_READY",
                "dependencies", Map.of(
                        "database", status(databaseUp),
                        "keycloak", status(keycloakUp),
                        "storage", status(storageUp)));
        return ResponseEntity.status(ready ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE).body(body);
    }

    private boolean databaseAvailable() {
        try {
            return Integer.valueOf(1).equals(jdbc.queryForObject("SELECT 1", Integer.class));
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private boolean storageAvailable() {
        try {
            return storage.isAvailable();
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static String status(boolean available) {
        return available ? "UP" : "DOWN";
    }
}
