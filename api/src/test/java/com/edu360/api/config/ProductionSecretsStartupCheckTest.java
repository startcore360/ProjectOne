package com.edu360.api.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.core.env.MapPropertySource;

class ProductionSecretsStartupCheckTest {
    private static final String[] REQUIRED = {
        "spring.datasource.url", "spring.datasource.username", "spring.datasource.password",
        "app.platform-admin-datasource.username", "app.platform-admin-datasource.password",
        "spring.security.oauth2.resourceserver.jwt.issuer-uri", "app.keycloak.base-url",
        "app.keycloak.realm", "app.keycloak.admin-client-id", "app.keycloak.admin-client-secret",
        "app.keycloak.frontend-client-id", "app.keycloak.platform-realm",
        "app.keycloak.identity-events-client-id", "app.keycloak.identity-events-client-secret",
        "app.keycloak.public-base-url", "app.keycloak.tenant-host-suffix",
        "app.keycloak.frontend-redirect-uris", "edu360.security.bank-account.active-key-id",
        "edu360.security.bank-account.keys"
    };

    @Test
    void rejectsMissingProductionSettingsWithoutPrintingValues() {
        ProductionSecretsStartupCheck check = new ProductionSecretsStartupCheck();
        check.setEnvironment(new MockEnvironment());

        IllegalStateException error = assertThrows(IllegalStateException.class, check::validateRequiredSettings);
        assertTrue(error.getMessage().contains("spring.datasource.password"));
        assertTrue(error.getMessage().contains("app.keycloak.admin-client-secret"));
        assertTrue(!error.getMessage().contains("test-secret-value"));
    }

    @Test
    void acceptsSettingsResolvedFromEnvironmentOrSecretManagerPropertySource() {
        Map<String, Object> values = new HashMap<>();
        for (String key : REQUIRED) values.put(key, "test-secret-value");
        MockEnvironment environment = new MockEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test-secrets", values));

        ProductionSecretsStartupCheck check = new ProductionSecretsStartupCheck();
        check.setEnvironment(environment);
        assertDoesNotThrow(check::validateRequiredSettings);
    }
}
