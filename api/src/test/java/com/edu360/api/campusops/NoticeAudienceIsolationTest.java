package com.edu360.api.campusops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

class NoticeAudienceIsolationTest {
    @Test
    void nonGuardianAudienceQueryIsBoundToTenantInstitutionAndActiveUserScope() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        when(permissions.can(any(RbacPrincipal.class),anyString(),any(RbacScope.class),any(RbacTarget.class)))
                .thenReturn(PermissionDecision.allow());
        CampusOperationsService service = new CampusOperationsService(jdbc,permissions,mock(AuditLogService.class));
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), student = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        TenantPrincipal principal = new TenantPrincipal(tenant, student, UserType.STUDENT, "Student", false);

        assertThat(service.listNotices(tenant, principal, institution)).isEmpty();

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForList(sql.capture(), args.capture());
        assertThat(sql.getValue()).contains("n.tenant_id=?", "n.institution_id=?",
                "n.audience_kind='INSTITUTION'", "n.audience_kind='STAFF' AND ?='STAFF'",
                "sp.tenant_id=n.tenant_id", "sp.institution_id=n.institution_id",
                "sa.institution_id=n.institution_id");
        assertThat(args.getValue()).contains(tenant, institution, student);
    }

    @Test
    void guardianAudienceCannotMatchClassWithoutAnActiveLinkInSameTenantAndInstitution() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        when(permissions.can(any(RbacPrincipal.class),anyString(),any(RbacScope.class),any(RbacTarget.class)))
                .thenReturn(PermissionDecision.allow());
        CampusOperationsService service = new CampusOperationsService(jdbc,permissions,mock(AuditLogService.class));
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), guardian = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        TenantPrincipal parent = new TenantPrincipal(tenant, guardian, UserType.GUARDIAN, "Parent", false);

        service.listNotices(tenant, parent, institution);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(sql.capture(), any(Object[].class));
        assertThat(sql.getValue()).contains("gl.tenant_id=n.tenant_id", "gl.status='ACTIVE'",
                "gp.user_account_id=?", "sp.institution_id=n.institution_id",
                "se.institution_id=sp.institution_id", "sec.class_id=n.audience_id");
        assertThat(sql.getValue()).doesNotContain("gl.status<>'BLOCKED'");
    }

    @Test
    void guardianNoticeQueryRequiresOwnActiveLinkAndMatchingInstitutionAndChildAcademicScope() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        when(permissions.can(any(RbacPrincipal.class),anyString(),any(RbacScope.class),any(RbacTarget.class)))
                .thenReturn(PermissionDecision.allow());
        CampusOperationsService service = new CampusOperationsService(jdbc,permissions,mock(AuditLogService.class));
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), guardian = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        TenantPrincipal parent = new TenantPrincipal(tenant, guardian, UserType.GUARDIAN, "Parent", false);

        assertThat(service.listNotices(tenant, parent, institution)).isEmpty();

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForList(sql.capture(), args.capture());
        assertThat(sql.getValue()).contains("gl.status='ACTIVE'", "gp.user_account_id=?",
                "sp.institution_id=n.institution_id", "se.institution_id=sp.institution_id",
                "sec.class_id=n.audience_id", "sec.section_id=n.audience_id",
                "sem.semester_id=n.audience_id", "pr.program_id=n.audience_id");
        assertThat(args.getValue()).contains(tenant, institution, guardian);
    }

    @Test
    void fn48_listNoticesPassesTheSharedAudienceRuleAndItsParametersLast() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
        when(permissions.can(any(RbacPrincipal.class),anyString(),any(RbacScope.class),any(RbacTarget.class)))
                .thenReturn(PermissionDecision.allow());
        CampusOperationsService service = new CampusOperationsService(jdbc,permissions,mock(AuditLogService.class));
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), staff = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        service.listNotices(tenant, new TenantPrincipal(tenant, staff, UserType.STAFF, "Teacher", false), institution);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForList(sql.capture(), args.capture());
        assertThat(sql.getValue()).contains(NoticeAudienceFilter.MEMBER_SQL);
        Object[] a = args.getValue();
        assertThat(a).hasSize(11);
        assertThat(java.util.Arrays.copyOfRange(a, 8, 11)).containsExactly("STAFF", staff, staff);
    }
}
