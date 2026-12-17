package com.edu360.api.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.files.FileService;
import com.edu360.api.governance.service.GrievanceService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** PDF-AG-3: a complainant sees only their own named submissions, after a GRIEVANCE_CASE_SUBMIT check. */
class GrievanceMySubmissionsTest {

    @Test
    @SuppressWarnings("unchecked")
    void listsOnlyTheCallersOwnSubmissionsAfterAuthorizing() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), user = UUID.randomUUID();
        when(permissions.targetScope(any(RbacPrincipal.class), eq(institution), isNull()))
                .thenReturn(RbacScope.institution(institution));
        when(jdbc.query(contains("complainant_user_id"), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of(new GrievanceService.MySubmissionView(
                        "GRV-2026-ABC", "GENERAL", "SUBMITTED", OffsetDateTime.now())));

        GrievanceService service = new GrievanceService(jdbc, permissions, mock(FileService.class),
                mock(AuditLogService.class));
        TenantPrincipal principal = new TenantPrincipal(tenant, user, UserType.GUARDIAN, "Parent", false);

        List<GrievanceService.MySubmissionView> mine = service.mySubmissions(principal, institution);

        verify(permissions).authorize(any(RbacPrincipal.class), eq("GRIEVANCE_CASE_SUBMIT"),
                any(RbacScope.class), eq(RbacTarget.NONE));
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).caseNumber()).isEqualTo("GRV-2026-ABC");
        assertThat(mine.get(0).status()).isEqualTo("SUBMITTED");
    }
}
