package com.edu360.api.guardian;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** R-10: links activate at sign-in, only for the signing-in guardian, and never block the sign-in. */
class GuardianLinkActivatorTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final GuardianLinkActivator activator = new GuardianLinkActivator(jdbc);

    @Test
    void updatesOnlyPendingLinksOfThatGuardianUser() {
        UUID tenant = UUID.randomUUID(), user = UUID.randomUUID();
        when(jdbc.update(anyString(), org.mockito.ArgumentMatchers.eq(user), org.mockito.ArgumentMatchers.eq(tenant), org.mockito.ArgumentMatchers.eq(tenant), org.mockito.ArgumentMatchers.eq(user))).thenReturn(2);
        assertEquals(2, activator.activateFor(tenant, user));
        verify(jdbc).update(argThat((String sql) -> sql.contains("status='PENDING_ACTIVATION'")
                && sql.contains("g.user_account_id=?") && sql.contains("SET status='ACTIVE'")),
                org.mockito.ArgumentMatchers.eq(user), org.mockito.ArgumentMatchers.eq(tenant), org.mockito.ArgumentMatchers.eq(tenant), org.mockito.ArgumentMatchers.eq(user));
    }

    @Test
    void aDatabaseErrorNeverStopsSignIn() {
        when(jdbc.update(anyString(), org.mockito.ArgumentMatchers.<Object>any(), org.mockito.ArgumentMatchers.<Object>any(), org.mockito.ArgumentMatchers.<Object>any(), org.mockito.ArgumentMatchers.<Object>any())).thenThrow(new RuntimeException("db"));
        assertEquals(0, activator.activateFor(UUID.randomUUID(), UUID.randomUUID()));
    }
}
