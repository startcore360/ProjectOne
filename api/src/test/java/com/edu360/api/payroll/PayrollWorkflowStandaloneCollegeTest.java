package com.edu360.api.payroll;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import com.edu360.api.approval.StandaloneCollegeApprovals;
import com.edu360.api.approval.StandaloneSchoolApprovals;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;

/** TPA-16: a standalone college's payroll goes HR Manager, then the college MONEY ladder. */
class PayrollWorkflowStandaloneCollegeTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID runId = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, UUID.randomUUID(), null, "Payroll", false);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final StandaloneSchoolApprovals school = mock(StandaloneSchoolApprovals.class);
    private final StandaloneCollegeApprovals college = mock(StandaloneCollegeApprovals.class);
    private PayrollWorkflowService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        service = new PayrollWorkflowService(jdbc, mock(PayrollOwnerAccessGuard.class), mock(AuditLogService.class));
        service.setStandaloneSchoolApprovals(school);
        // Not a standalone school: the school facade answers null (Mockito would otherwise give an empty list).
        when(school.stepRoles(any(), any(), any(), any())).thenReturn(null);
        service.setStandaloneCollegeApprovals(college);
        TenantContext.set(tenant, IsolationMode.SHARED, null, "ALL", java.util.Set.of(institution),
                "PAYROLL_OFFICER", ScopeType.INSTITUTION);
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true);
        when(rs.getObject("payroll_run_id", UUID.class)).thenReturn(runId);
        when(rs.getObject("institution_id", UUID.class)).thenReturn(institution);
        when(rs.getObject("created_by", UUID.class)).thenReturn(actor.userAccountId());
        when(rs.getString("status")).thenReturn("DRAFT");
        when(rs.getString("institution_type")).thenReturn("COLLEGE");
        when(jdbc.query(contains("FROM app.payroll_run r"), any(ResultSetExtractor.class), any(Object[].class)))
                .thenAnswer(inv -> ((ResultSetExtractor<?>) inv.getArgument(1)).extractData(rs));
        when(jdbc.queryForObject(contains("FROM app.payroll_line"), eq(Integer.class), any(Object[].class)))
                .thenReturn(12);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void collegePayrollUsesTheHrThenMoneyLadder() {
        List<String> ladder = List.of("HR_MANAGER", "PRINCIPAL_COLLEGE", "MANAGEMENT");
        when(college.hrThenMoneyStepRoles(tenant, institution, "PAYROLL_OFFICER")).thenReturn(ladder);

        PayrollWorkflowService.WorkflowResult result = service.submit(tenant, actor, institution, runId);

        assertThat(result.status()).isEqualTo("SUBMITTED");
        assertThat(result.message()).contains("the HR Manager, then the Principal, then Management");
        verify(school).insertSteps(eq(tenant), any(UUID.class), eq(ladder), eq(actor.userAccountId()), any());
        verify(jdbc, never()).update(contains("INSERT INTO app.approval_step"), any(Object[].class));
    }

    @Test
    void otherCollegesKeepTheSinglePrincipalStep() {
        // Neither facade claims the tenant (both return null): the legacy single step is written.
        when(college.hrThenMoneyStepRoles(any(), any(), any())).thenReturn(null);
        PayrollWorkflowService.WorkflowResult result = service.submit(tenant, actor, institution, runId);

        assertThat(result.status()).isEqualTo("SUBMITTED");
        verify(jdbc).update(contains("INSERT INTO app.approval_step"), eq(tenant), any(UUID.class), any(UUID.class),
                eq(1), eq("PRINCIPAL_COLLEGE"), eq("PENDING"), any(), any(), any(), any());
        verify(school, never()).insertSteps(any(), any(), any(), any(), any());
    }
}
