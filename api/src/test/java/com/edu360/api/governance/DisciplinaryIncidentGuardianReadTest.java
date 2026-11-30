package com.edu360.api.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.files.FileService;
import com.edu360.api.governance.service.DisciplinaryIncidentService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.security.access.AccessDeniedException;
import org.mockito.ArgumentCaptor;

class DisciplinaryIncidentGuardianReadTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final DisciplinaryIncidentService service =
            new DisciplinaryIncidentService(jdbc, permissions, mock(FileService.class), audit);

    @Test
    void guardianListQueryIsRestrictedToTheirOwnActiveGuardianLinks() {
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), guardian = UUID.randomUUID();
        TenantPrincipal principal = new TenantPrincipal(tenant, guardian, UserType.GUARDIAN, "Parent", false);
        when(jdbc.query(anyString(), any(RowMapper.class), eq(tenant), eq(institution), eq(guardian)))
                .thenReturn(List.of());

        assertThat(service.list(principal, institution)).isEmpty();

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class), eq(tenant), eq(institution), eq(guardian));
        assertThat(sql.getValue()).contains("student_guardian_link", "guardian_profile",
                "gl.status='ACTIVE'", "gp.user_account_id=?", "di.parent_view_enabled=true",
                "sp.institution_id=di.institution_id");
    }

    @Test
    void guardianCannotOpenAnIncidentForAChildWithoutAnActiveGuardianLink() {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),guardian=UUID.randomUUID();
        UUID student=UUID.randomUUID(),incidentId=UUID.randomUUID();
        TenantPrincipal principal=new TenantPrincipal(tenant,guardian,UserType.GUARDIAN,"Parent",false);
        var incident=new DisciplinaryIncidentService.Incident(incidentId,institution,student,"Student Name",
                LocalDate.now(),"LOW","Incident details",null,"RECORDED",OffsetDateTime.now());
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),eq(tenant),eq(incidentId))).thenReturn(incident);
        when(jdbc.queryForObject(anyString(),eq(Integer.class),eq(tenant),eq(institution),eq(student),eq(guardian))).thenReturn(0);

        assertThatThrownBy(()->service.get(principal,incidentId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("not found");
    }

    @Test
    void guardianCannotOpenIncidentWhenLinkIsInactiveOrParentViewIsDisabled() {
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), guardian = UUID.randomUUID();
        UUID student = UUID.randomUUID(), incidentId = UUID.randomUUID();
        TenantPrincipal principal = new TenantPrincipal(tenant, guardian, UserType.GUARDIAN, "Parent", false);
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq(tenant), eq(incidentId)))
                .thenReturn(new DisciplinaryIncidentService.Incident(incidentId, institution, student,
                        "Child", LocalDate.of(2026, 11, 1), "LOW", "Description", null,
                        "RECORDED", OffsetDateTime.parse("2026-11-01T10:00:00Z")));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(tenant), eq(institution), eq(student), eq(guardian)))
                .thenReturn(0);

        assertThatThrownBy(() -> service.get(principal, incidentId))
                .isInstanceOf(com.edu360.api.exception.ResourceNotFoundException.class);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForObject(sql.capture(), eq(Integer.class), eq(tenant), eq(institution), eq(student), eq(guardian));
        assertThat(sql.getValue()).contains("di.institution_id=?", "sp.institution_id=di.institution_id",
                "di.parent_view_enabled=true", "gl.status='ACTIVE'", "gp.user_account_id=?");
    }

    @Test
    void nonGuardianWithoutIncidentViewPermissionIsRefused() {
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), user = UUID.randomUUID();
        TenantPrincipal principal = new TenantPrincipal(tenant, user, UserType.STUDENT, "Student", false);
        when(permissions.targetScope(any(RbacPrincipal.class), eq(institution), isNull()))
                .thenReturn(RbacScope.institution(institution));
        doThrow(new AccessDeniedException("not allowed")).when(permissions)
                .authorize(any(RbacPrincipal.class), eq("DISCIPLINARY_INCIDENT_VIEW"),
                        any(RbacScope.class), any(RbacTarget.class));

        assertThatThrownBy(() -> service.list(principal, institution))
                .isInstanceOf(AccessDeniedException.class);
    }
}
