package com.edu360.api.config.keycloak;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.edu360.api.config.keycloak.KeycloakRealmSecurityService.RealmSecuritySettings;

/** A saved security policy counts as applied only when Keycloak itself reports the same values. */
class KeycloakRealmSecurityVerifyTest {

    private static final RealmSecuritySettings TEN_FAILURES = new RealmSecuritySettings(12, true, true, 10, 30, 30);

    private KeycloakRealmSecurityService serviceReporting(Map<String, Object> liveRealm) {
        KeycloakAdminClient admin = mock(KeycloakAdminClient.class);
        when(admin.adminGet(eq("tenant-a"), eq(Map.class))).thenReturn(liveRealm);
        return new KeycloakRealmSecurityService(admin, new KeycloakProperties());
    }

    private static Map<String, Object> live(int failureFactor, int idleSeconds) {
        return Map.of("bruteForceProtected", true, "failureFactor", failureFactor, "maxFailureWaitSeconds", 1800,
                "waitIncrementSeconds", 1800, "maxDeltaTimeSeconds", 1800, "ssoSessionIdleTimeout", idleSeconds);
    }

    @Test
    @DisplayName("Keycloak holds the same values: the realm counts as applied")
    void acceptsMatchingRealm() {
        var service = serviceReporting(live(10, 1800));
        assertThatCode(() -> service.verifyRealmSettings("tenant-a", TEN_FAILURES)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Keycloak still holds the old idle timeout: the realm is reported as failed")
    void rejectsOldIdleTimeout() {
        var service = serviceReporting(live(10, 600));
        assertThatThrownBy(() -> service.verifyRealmSettings("tenant-a", TEN_FAILURES))
                .isInstanceOf(KeycloakProvisioningException.class)
                .hasMessageContaining("ssoSessionIdleTimeout");
    }

    @Test
    @DisplayName("Keycloak still holds the old limit: the realm is reported as failed")
    void rejectsOldLimit() {
        var service = serviceReporting(live(5, 1800));
        assertThatThrownBy(() -> service.verifyRealmSettings("tenant-a", TEN_FAILURES))
                .isInstanceOf(KeycloakProvisioningException.class)
                .hasMessageContaining("failureFactor");
    }

    @Test
    @DisplayName("Keycloak answers with nothing: never reported as applied")
    void rejectsEmptyAnswer() {
        var service = serviceReporting(null);
        assertThatThrownBy(() -> service.verifyRealmSettings("tenant-a", TEN_FAILURES))
                .isInstanceOf(KeycloakProvisioningException.class);
    }
}
