package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import com.edu360.api.approval.StandaloneCollegeApprovals;
import com.edu360.api.approval.StandaloneSchoolApprovals;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;

/** TPA-16: a standalone college sends its exam timetable up its own ladder (Vice Principal (College) first). */
class ExaminationServiceStandaloneCollegeTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID cycle = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, UUID.randomUUID(), null, "Exam", false);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final StandaloneSchoolApprovals school = mock(StandaloneSchoolApprovals.class);
    private final StandaloneCollegeApprovals college = mock(StandaloneCollegeApprovals.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private ExaminationService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        service = new ExaminationService(jdbc, permissions);
        when(permissions.can(any(), anyString(), any(), any()))
                .thenReturn(com.edu360.api.rbac.PermissionDecision.allow());
        service.setStandaloneSchoolApprovals(school);
        service.setStandaloneCollegeApprovals(college);
        TenantContext.set(tenant, IsolationMode.SHARED, null, "ALL", java.util.Set.of(institution),
                "EXAM_CONTROLLER", ScopeType.INSTITUTION);
        when(jdbc.query(contains("FROM app.exam_cycle"), any(ResultSetExtractor.class), eq(tenant), eq(cycle)))
                .thenReturn(Map.of("institutionId", institution, "status", "DRAFT", "name", "Mid term"));
        when(jdbc.queryForObject(contains("FROM app.exam_schedule"), eq(Integer.class), any(Object[].class)))
                .thenReturn(3);
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void standaloneCollegeGoesToTheVicePrincipalFirst() {
        when(college.isStandaloneCollege(tenant)).thenReturn(true);
        when(college.examTimetableStepRoles(tenant, institution, "EXAM_CONTROLLER"))
                .thenReturn(List.of("VICE_PRINCIPAL_COLLEGE"));

        Map<String, Object> result = service.submitForApproval(tenant, actor, cycle);

        assertThat(result.get("status")).isEqualTo("PENDING_APPROVAL");
        assertThat((String) result.get("message")).contains("the Vice Principal");
        verify(college).insertSteps(eq(tenant), any(UUID.class), eq(List.of("VICE_PRINCIPAL_COLLEGE")),
                eq(actor.userAccountId()), any());
    }

    @Test
    void otherTenantTypesKeepRefusing() {
        assertThatThrownBy(() -> service.submitForApproval(tenant, actor, cycle))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("does not send exam timetables for approval");
        verify(jdbc, org.mockito.Mockito.never()).update(contains("INSERT INTO app.approval_request"),
                any(Object[].class));
    }

    @Test
    void standaloneCollegeCyclesSayApprovalIsRequired() {
        when(college.isStandaloneCollege(tenant)).thenReturn(true);
        when(jdbc.queryForList(anyString(), any(Object[].class)))
                .thenReturn(List.of(Map.of("exam_cycle_id", cycle, "status", "DRAFT")));
        List<Map<String, Object>> rows = service.cycles(tenant, actor, institution);
        assertThat(rows.get(0).get("approval_required")).isEqualTo(true);
    }
}
