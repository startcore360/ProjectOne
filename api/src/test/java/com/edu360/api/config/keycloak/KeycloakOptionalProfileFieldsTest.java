package com.edu360.api.config.keycloak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Students have no email; Keycloak's default profile makes email/firstName/lastName required, which
 * blocks their sign-in with "Account is not fully set up". The baseline removes that rule.
 */
class KeycloakOptionalProfileFieldsTest {

    private static final String PATH = "tenant-a/users/profile";

    private static Map<String, Object> field(String name, boolean required) {
        return required
                ? Map.of("name", name, "required", Map.of("roles", List.of("user")))
                : Map.of("name", name);
    }

    @Test
    @DisplayName("Required email, firstName and lastName become optional; username is left alone")
    @SuppressWarnings("unchecked")
    void removesRequiredRule() {
        KeycloakAdminClient admin = mock(KeycloakAdminClient.class);
        when(admin.adminGet(eq(PATH), eq(Map.class))).thenReturn(Map.of(
                "unmanagedAttributePolicy", "ENABLED",
                "attributes", List.of(field("username", false), field("email", true),
                        field("firstName", true), field("lastName", true))));

        new KeycloakRealmSecurityService(admin, new KeycloakProperties()).ensureOptionalProfileFields("tenant-a");

        ArgumentCaptor<Object> body = ArgumentCaptor.forClass(Object.class);
        verify(admin).adminPut(eq(PATH), body.capture());
        Map<String, Object> sent = (Map<String, Object>) body.getValue();
        assertThat(sent).containsEntry("unmanagedAttributePolicy", "ENABLED");
        List<Map<String, Object>> attributes = (List<Map<String, Object>>) sent.get("attributes");
        assertThat(attributes).hasSize(4).allSatisfy(a -> assertThat(a).doesNotContainKey("required"));
    }

    @Test
    @DisplayName("Already optional: nothing is written")
    void noChangeNoWrite() {
        KeycloakAdminClient admin = mock(KeycloakAdminClient.class);
        when(admin.adminGet(eq(PATH), eq(Map.class))).thenReturn(Map.of(
                "attributes", List.of(field("username", false), field("email", false))));

        new KeycloakRealmSecurityService(admin, new KeycloakProperties()).ensureOptionalProfileFields("tenant-a");

        verify(admin, never()).adminPut(any(), any());
    }
}
