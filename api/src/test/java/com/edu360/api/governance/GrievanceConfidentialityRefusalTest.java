package com.edu360.api.governance;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.files.FileService;
import com.edu360.api.governance.service.GrievanceService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class GrievanceConfidentialityRefusalTest {
    @Test
    void nonAllowedRoleReceivesMaskedNotFoundRefusal() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID();
        UUID user = UUID.randomUUID(), caseId = UUID.randomUUID();
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq(tenant), eq(caseId)))
                .thenReturn(Map.of("institutionId", institution));
        when(permissions.targetScope(any(RbacPrincipal.class), eq(institution), isNull()))
                .thenReturn(RbacScope.institution(institution));
        when(permissions.can(any(RbacPrincipal.class), eq("GRIEVANCE_CASE_VIEW"),
                any(RbacScope.class), any())).thenReturn(null);

        GrievanceService service = new GrievanceService(jdbc, permissions, mock(FileService.class),
                mock(AuditLogService.class));
        TenantPrincipal principal = new TenantPrincipal(tenant, user, UserType.STUDENT, "Student", false);

        assertThatThrownBy(() -> service.get(principal, caseId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("not found");
    }
}
