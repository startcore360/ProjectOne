package com.edu360.api.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import com.edu360.api.files.FileStorage;
import com.edu360.api.platform.PlatformRole;

import static org.mockito.Mockito.mock;

class HealthControllerTest {
    @Test
    void publicLivenessDisclosesOnlyProcessStatus() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        KeycloakReadinessProbe keycloak = mock(KeycloakReadinessProbe.class);
        FileStorage storage = mock(FileStorage.class);
        HealthController controller = new HealthController(jdbc, keycloak, storage);

        assertEquals(Map.of("status", "UP"), controller.up());
        verifyNoInteractions(jdbc, keycloak, storage);
    }

    @Test
    void readinessRejectsTenantPrincipals() {
        HealthController controller = new HealthController(
                mock(JdbcTemplate.class), mock(KeycloakReadinessProbe.class), mock(FileStorage.class));
        Authentication tenant = new UsernamePasswordAuthenticationToken(
                new TenantPrincipal(UUID.randomUUID(), UUID.randomUUID(), null, "Tenant user", false), "N/A");

        assertThrows(AccessDeniedException.class, () -> controller.readiness(tenant));
    }

    @Test
    void platformReadinessReturnsDependencyStatesWithoutHostDetails() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        KeycloakReadinessProbe keycloak = mock(KeycloakReadinessProbe.class);
        FileStorage storage = mock(FileStorage.class);
        when(jdbc.queryForObject("SELECT 1", Integer.class)).thenReturn(1);
        when(keycloak.isAvailable()).thenReturn(false);
        when(storage.isAvailable()).thenReturn(true);
        HealthController controller = new HealthController(jdbc, keycloak, storage);
        Authentication platform = new UsernamePasswordAuthenticationToken(
                new PlatformPrincipal(UUID.randomUUID(), PlatformRole.PLATFORM_ADMIN, "platform@example.test", false),
                "N/A");

        var response = controller.readiness(platform);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals("NOT_READY", response.getBody().get("status"));
        assertEquals(Map.of("database", "UP", "keycloak", "DOWN", "storage", "UP"),
                response.getBody().get("dependencies"));
    }
}
