package com.edu360.api.academic;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.files.FileService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.fasterxml.jackson.databind.ObjectMapper;

/** FN-52 (Round 4): a student or parent lists only published work of their own section; staff are unchanged. */
class AssignmentOwnListTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final AssignmentService service = new AssignmentService(jdbc, mock(FileService.class), permissions, new ObjectMapper());
    private final UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), institution = UUID.randomUUID();

    private void list(UserType type) {
        when(permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.allow());
        service.list(tenant, new TenantPrincipal(tenant, user, type, "Someone", false), institution, null);
    }

    @Test
    void studentListIsLimitedToOwnPublishedWork() {
        list(UserType.STUDENT);
        verify(jdbc).queryForList(argThat((String sql) -> sql.contains("a.status = 'PUBLISHED'")),
                eq(tenant), eq(institution), eq(institution), eq(null), eq(null), eq(true), eq(user), eq(user));
    }

    @Test
    void guardianListIsLimitedToo() {
        list(UserType.GUARDIAN);
        verify(jdbc).queryForList(anyString(), eq(tenant), eq(institution), eq(institution), eq(null), eq(null), eq(true), eq(user), eq(user));
    }

    @Test
    void staffListIsNotLimited() {
        list(UserType.STAFF);
        verify(jdbc).queryForList(anyString(), eq(tenant), eq(institution), eq(institution), eq(null), eq(null), eq(false), eq(user), eq(user));
    }
}
