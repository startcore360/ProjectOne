package com.edu360.api.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.files.FileService;
import com.edu360.api.governance.service.GrievanceService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class GrievanceEscalationTest {
    @Test
    void overdueCaseIsMarkedOnceAndAnEscalatedTimelineActionIsInserted() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        AuditLogService audit = mock(AuditLogService.class);
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), actor = UUID.randomUUID();
        UUID caseId = UUID.randomUUID();
        OffsetDateTime submitted = OffsetDateTime.parse("2026-11-01T10:00:00Z");
        OffsetDateTime due = OffsetDateTime.parse("2026-11-08T10:00:00Z");
        TenantPrincipal principal = new TenantPrincipal(tenant, actor, UserType.STAFF, "Case manager", false);
        when(permissions.targetScope(any(RbacPrincipal.class), eq(institution), any())).thenReturn(RbacScope.institution(institution));
        when(jdbc.query(anyString(), any(RowMapper.class), eq(tenant), eq(institution)))
                .thenReturn(List.of(Map.of("caseId", caseId, "caseNumber", "GRV-2026-0001",
                        "dueAt", due, "submittedAt", submitted)));
        when(jdbc.update(org.mockito.ArgumentMatchers.contains("UPDATE app.grievance_case"),
                org.mockito.ArgumentMatchers.<Object[]>any())).thenReturn(1);

        GrievanceService service = new GrievanceService(jdbc, permissions, mock(FileService.class), audit);

        assertThat(service.escalateOverdue(principal, institution)).isEqualTo(1);

        ArgumentCaptor<String> insertSql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(insertSql.capture(),
                org.mockito.ArgumentMatchers.<Object[]>argThat(args -> args.length == 6
                        && args[3].toString().contains("GRV-2026-0001")
                        && actor.equals(args[4]) && actor.equals(args[5])));
        assertThat(insertSql.getValue()).contains("'ESCALATED'", "INSERT INTO app.grievance_action");
        verify(audit).record(any(com.edu360.api.audit.AuditEntry.class));
    }
}
