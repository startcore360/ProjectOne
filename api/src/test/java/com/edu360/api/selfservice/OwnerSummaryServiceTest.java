package com.edu360.api.selfservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.security.access.AccessDeniedException;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.TenantContext;

class OwnerSummaryServiceTest {
    private final UUID tenantId = UUID.randomUUID();
    private final TenantPrincipal caller = new TenantPrincipal(tenantId, UUID.randomUUID(), UserType.STAFF, "Owner", false);
    private NamedParameterJdbcTemplate jdbc;
    private PermissionEvaluatorService permissions;
    private OwnerSummaryService service;

    @BeforeEach
    void setUp() {
        jdbc = mock(NamedParameterJdbcTemplate.class);
        permissions = mock(PermissionEvaluatorService.class);
        service = new OwnerSummaryService(jdbc, permissions);
        TenantContext.set(tenantId, null, null, "LIST", Set.of(UUID.randomUUID()), "SCHOOL_ADMIN", ScopeType.INSTITUTION);
        when(jdbc.queryForObject(any(String.class), any(SqlParameterSource.class), eq(Long.class))).thenAnswer(invocation ->
                ((String) invocation.getArgument(0)).contains("staff_category IS NULL") ? 0L : 3L);
        when(jdbc.queryForMap(any(String.class), any(SqlParameterSource.class))).thenReturn(Map.of(
                "collected", new BigDecimal("1000"), "pending", new BigDecimal("200"), "overdue", new BigDecimal("50"),
                "amount", new BigDecimal("50"), "invoices", 2L));
        when(jdbc.queryForObject(contains("v_fee_collection_detail"), any(SqlParameterSource.class), eq(BigDecimal.class)))
                .thenReturn(new BigDecimal("400"));
    }

    @AfterEach
    void clearTenantContext() { TenantContext.clear(); }

    private void deny(String action) {
        doThrow(new AccessDeniedException("denied"))
                .when(permissions).authorize(any(RbacPrincipal.class), eq(action), any(RbacScope.class), any(RbacTarget.class));
    }

    @Test
    void ownerSeesInstitutionTotalsMoneyAndTheExpandedSetupGuide() {
        var extras = service.compute(tenantId, caller, 4L);

        assertThat(extras.totalStudents()).isEqualTo(3L);
        assertThat(extras.totalStaff()).isEqualTo(3L);
        assertThat(extras.money().collectedThisMonth()).isEqualByComparingTo("400");
        assertThat(extras.money().overdue()).isEqualByComparingTo("50");
        assertThat(extras.setup()).hasSize(12);
        assertThat(extras.setup()).allMatch(OwnerSummaryService.SetupStep::done);
        assertThat(extras.setup().stream().filter(step -> step.key().equals("staff_category")).findFirst().orElseThrow().done()).isTrue();
        assertThat(extras.setup().stream().filter(step -> step.key().equals("attendance_location")).findFirst().orElseThrow().path())
                .isEqualTo("/university/setup/check-in-location");
        assertThat(extras.setup().stream().filter(step -> step.key().equals("principal_approver")).findFirst().orElseThrow().path())
                .isEqualTo("/university/institutions");
        assertThat(extras.setup().stream().filter(step -> step.key().equals("leave_policy")).findFirst().orElseThrow().path())
                .endsWith("/leave-policy");
        assertThat(extras.setup().stream().filter(step -> step.key().equals("fees")).findFirst().orElseThrow().path())
                .isEqualTo("/finance/structures");
        assertThat(extras.metrics()).containsKeys("pendingAdmissions", "documentsPending", "staffAttendanceToday",
                "studentAttendanceToday", "pendingApprovals", "resultsAwaitingApproval", "staffOnLeave", "substitutesNeededToday");
    }

    @Test
    void staffCategorySetupRemainsOpenWhenAnAssignedStaffMemberIsUncategorised() {
        when(jdbc.queryForObject(contains("staff_category IS NULL"), any(SqlParameterSource.class), eq(Long.class)))
                .thenReturn(1L);

        var extras = service.compute(tenantId, caller, 4L);

        assertThat(extras.setup().stream().filter(step -> step.key().equals("staff_category"))
                .findFirst().orElseThrow().done()).isFalse();
    }

    @Test
    void collegeSetupGuideUsesSeparateProgramSemesterAndCourseSteps() {
        when(jdbc.queryForObject(contains("SELECT institution_type"), org.mockito.ArgumentMatchers.<java.util.Map<String, ?>>any(), eq(String.class)))
                .thenReturn("COLLEGE");

        var extras = service.compute(tenantId, caller, 4L);

        assertThat(extras.setup()).hasSize(13);
        assertThat(extras.setup()).extracting(OwnerSummaryService.SetupStep::key)
                .contains("program", "semester", "subjects", "staff_category", "principal_approver",
                        "attendance_location", "leave_policy", "fees", "students");
        assertThat(extras.setup().stream().filter(step -> step.key().equals("program")).findFirst().orElseThrow().label())
                .isEqualTo("Program");
        assertThat(extras.setup().stream().filter(step -> step.key().equals("semester")).findFirst().orElseThrow().label())
                .isEqualTo("Semester");
        assertThat(extras.setup().stream().filter(step -> step.key().equals("subjects")).findFirst().orElseThrow().label())
                .isEqualTo("Courses");
    }

    @Test
    void roleWithoutLedgerActionGetsNoMoneyObjectOrMoneyMetricFields() {
        deny("LEDGER_VIEW");
        deny("STRUCTURE_MANAGE");

        var extras = service.compute(tenantId, caller, 4L);

        assertThat(extras.money()).isNull();
        assertThat(extras.setup()).isNull();
        assertThat(extras.metrics()).doesNotContainKeys("feesCollectedThisMonth", "feesDueToday", "overdueFees", "revenueTrend");
        assertThat(extras.totalStudents()).isEqualTo(3L);
    }

    @Test
    void missingInstitutionScopeFailsClosedInsteadOfReturningTenantWideCounts() {
        TenantContext.clear();

        var extras = service.compute(tenantId, caller, null);

        assertThat(extras.totalStudents()).isNull();
        assertThat(extras.totalStaff()).isNull();
        assertThat(extras.money()).isNull();
        assertThat(extras.metrics().get("students").status()).isEqualTo("DENIED");
        assertThat(extras.metrics().get("pendingAdmissions").status()).isEqualTo("DENIED");
    }

    @Test
    void oneBrokenMetricReadDoesNotBlankOtherDashboardFigures() {
        when(jdbc.queryForMap(any(String.class), any(SqlParameterSource.class))).thenThrow(new IllegalStateException("read view unavailable"));

        var extras = service.compute(tenantId, caller, 0L);

        assertThat(extras.totalStudents()).isEqualTo(3L);
        assertThat(extras.setup()).isNotNull();
        assertThat(extras.metrics().get("studentAttendanceToday").status()).isEqualTo("ERROR");
        assertThat(extras.metrics().get("pendingAdmissions").status()).isEqualTo("SUCCESS");
    }
}
