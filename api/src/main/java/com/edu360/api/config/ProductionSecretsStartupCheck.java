package com.edu360.api.config;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Fail-fast production profile guard. Values are resolved from the Spring Environment,
 * allowing deployment environment variables or an approved secrets-manager property source.
 * Secret values are never included in the exception or logs.
 */
@Component
@Profile("prod")
public class ProductionSecretsStartupCheck implements ApplicationRunner, EnvironmentAware {
    private static final List<String> REQUIRED_SETTINGS = List.of(
            "spring.datasource.url",
            "spring.datasource.username",
            "spring.datasource.password",
            "app.platform-admin-datasource.username",
            "app.platform-admin-datasource.password",
            "spring.security.oauth2.resourceserver.jwt.issuer-uri",
            "app.keycloak.base-url",
            "app.keycloak.realm",
            "app.keycloak.admin-client-id",
            "app.keycloak.admin-client-secret",
            "app.keycloak.frontend-client-id",
            "app.keycloak.platform-realm",
            "app.keycloak.identity-events-client-id",
            "app.keycloak.identity-events-client-secret",
            "app.keycloak.public-base-url",
            "app.keycloak.tenant-host-suffix",
            "app.keycloak.frontend-redirect-uris",
            "edu360.security.bank-account.active-key-id",
            "edu360.security.bank-account.keys"
    );

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {
        validateRequiredSettings();
    }

    void validateRequiredSettings() {
        List<String> missing = new ArrayList<>();
        for (String key : REQUIRED_SETTINGS) {
            String value = environment == null ? null : environment.getProperty(key);
            if (value == null || value.isBlank() || value.contains("${")) {
                missing.add(key);
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "Production startup stopped because required environment/secrets-manager settings are missing: "
                    + String.join(", ", missing)
                    + ". Set these in the deployment environment or approved secrets manager; do not commit secret values. "
                    + "Contact Platform Operations before retrying.");
        }
    }
}
