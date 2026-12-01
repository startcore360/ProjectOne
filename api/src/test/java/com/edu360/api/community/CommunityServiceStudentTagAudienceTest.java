package com.edu360.api.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.institution.AcademicCalendarEventRepository;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.mockito.ArgumentCaptor;

class CommunityServiceStudentTagAudienceTest {
    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    void candidateQueryIsRestrictedToSelectedSectionAndReturnsOnlySafeFields() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        CommunityAudienceResolver audiences = mock(CommunityAudienceResolver.class);
        UUID tenant = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID institution = UUID.randomUUID();
        UUID section = UUID.randomUUID();
        RbacPrincipal principal = new RbacPrincipal(tenant,user);
        TenantContext.set(tenant,IsolationMode.SHARED,null,"ALL",Set.of(),"TEACHER",ScopeType.INSTITUTION);

        when(jdbc.queryForObject(contains("select count(*) from app.institution"),
                eq(Integer.class),any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(contains("select count(*) from app.section"),
                eq(Integer.class),any(Object[].class))).thenReturn(1);
        PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);\n        when(permissions.can(eq(principal),eq("COMMUNITY_POST_DIRECT"),eq(RbacScope.institution(institution)),eq(RbacTarget.NONE))).thenReturn(PermissionDecision.allow());\n        when(audiences.resolve(principal,institution)).thenReturn(
                List.of(new CommunityAudienceResolver.Audience(institution,"SECTION",section)));
        when(audiences.canSee(principal,institution,"SECTION",section)).thenReturn(true);
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(
                Map.of("student_profile_id",UUID.randomUUID(),"first_name","Asha",
                        "class_name","Class 8 · A","photo_consent",true)));

        CommunityService service = new CommunityService(jdbc,audiences,permissions,
                mock(AuditLogService.class),mock(AcademicCalendarEventRepository.class));
        List<Map<String,Object>> candidates = service.studentTagCandidates(principal,institution,"SECTION",section);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> parameters = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForList(sql.capture(),parameters.capture());
        assertThat(sql.getValue()).contains("AND e.section_id=?");
        assertThat(parameters.getValue()).containsExactly("COMMUNITY",tenant,institution,section);
        assertThat(candidates).hasSize(1);
        assertThat(candidates.get(0).keySet()).containsExactlyInAnyOrder(
                "student_profile_id","first_name","class_name","photo_consent");
    }
}
