package com.edu360.api.governance;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;
import java.time.OffsetDateTime;
import java.util.List;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.files.FileService;
import com.edu360.api.governance.service.GrievanceService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import org.springframework.jdbc.core.RowMapper;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class GrievanceConfidentialityRefusalTest {
    @Test
    void overdueGrievanceIsMarkedAndAnEscalatedTimelineActionIsAppended() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        AuditLogService audit=mock(AuditLogService.class);
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),actor=UUID.randomUUID(),caseId=UUID.randomUUID();
        TenantPrincipal principal=new TenantPrincipal(tenant,actor,UserType.STAFF,"Case manager",false);
        when(permissions.targetScope(any(RbacPrincipal.class),eq(institution),isNull()))
                .thenReturn(RbacScope.institution(institution));
        when(permissions.can(any(RbacPrincipal.class),eq("GRIEVANCE_CASE_ASSIGN"),any(RbacScope.class),any()))
                .thenReturn(PermissionDecision.allow());
        var dueCase=Map.<String,Object>of("caseId",caseId,"caseNumber","GRV-2026-0001",
                "dueAt",OffsetDateTime.now().minusDays(1),"submittedAt",OffsetDateTime.now().minusDays(5));
        doReturn(List.of(dueCase)).when(jdbc).query(anyString(),any(RowMapper.class),eq(tenant),eq(institution));
        doReturn(1).when(jdbc).update(org.mockito.ArgumentMatchers.contains("UPDATE app.grievance_case"),any(Object[].class));

        GrievanceService service=new GrievanceService(jdbc,permissions,mock(FileService.class),audit);

        assertThat(service.escalateOverdue(principal,institution)).isEqualTo(1);
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("INSERT INTO app.grievance_action"),
                org.mockito.ArgumentMatchers.<Object[]>any());
        verify(audit).record(any());
    }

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
