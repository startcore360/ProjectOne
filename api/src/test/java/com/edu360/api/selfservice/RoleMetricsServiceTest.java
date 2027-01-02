package com.edu360.api.selfservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import com.edu360.api.rbac.UserRoleAssignment;
import com.edu360.api.selfservice.OwnerSummaryService.MetricResult;
import com.edu360.api.tenant.TenantContext;

class RoleMetricsServiceTest {
    private final UUID tenantId = UUID.randomUUID();
    private final UUID institutionId = UUID.randomUUID();
    private final UUID departmentId = UUID.randomUUID();
    private final TenantPrincipal caller = new TenantPrincipal(tenantId, UUID.randomUUID(), UserType.STAFF, "Staff", false);
    private NamedParameterJdbcTemplate jdbc;
    private PermissionEvaluatorService permissions;
    private RoleMetricsService service;

    @BeforeEach
    void setUp() {
        jdbc = mock(NamedParameterJdbcTemplate.class);
        permissions = mock(PermissionEvaluatorService.class);
        service = new RoleMetricsService(jdbc, permissions);
        institutionCaller("SCHOOL_ADMIN");
        when(jdbc.queryForObject(any(String.class), any(SqlParameterSource.class), eq(Long.class))).thenReturn(5L);
        Map<String, Object> row = new HashMap<>();
        for (String column : List.of("items", "overdue", "issued_today", "routes", "allocated", "capacity", "mine", "linked",
                "active", "pending", "deactivated", "assessed", "readable", "attendance", "academic", "present", "absent", "on_leave", "marked")) {
            row.put(column, 2L);
        }
        row.put("amount", new BigDecimal("750.00"));
        row.put("next_name", "Mid Term");
        row.put("next_date", "2027-01-04");
        when(jdbc.queryForMap(any(String.class), any(SqlParameterSource.class))).thenReturn(row);
        when(jdbc.queryForList(contains("payroll_run"), any(SqlParameterSource.class)))
                .thenReturn(List.of(Map.of("month", "2026-11", "status", "LOCKED")));
    }

    @AfterEach
    void clearContext() { TenantContext.clear(); }

    private void institutionCaller(String role) {
        TenantContext.set(tenantId, null, null, "LIST", Set.of(institutionId), role, ScopeType.INSTITUTION);
    }

    private void tenantCaller(String role) {
        TenantContext.set(tenantId, null, null, "ALL", Set.of(), role, ScopeType.TENANT);
    }

    private void departmentCaller() {
        TenantContext.set(tenantId, null, null, "LIST", Set.of(institutionId), "HEAD_OF_DEPARTMENT", ScopeType.DEPARTMENT);
        when(permissions.activeAssignment(any())).thenReturn(Optional.of(UserRoleAssignment.builder()
                .scopeType(ScopeType.DEPARTMENT).institutionId(institutionId).departmentId(departmentId).build()));
        // Exact scope: the HOD holds nothing at institution level.
        doThrow(new AccessDeniedException("denied")).when(permissions)
                .authorize(any(), any(), eq(RbacScope.institution(institutionId)), any());
    }

    private void denyEverything() {
        doThrow(new AccessDeniedException("denied")).when(permissions)
                .authorize(any(RbacPrincipal.class), any(String.class), any(RbacScope.class), any(RbacTarget.class));
    }

    private MetricResult one(String key) { return service.computeMetric(tenantId, caller, institutionId, key); }

    private String countSql(String table) {
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc, atLeastOnce()).queryForObject(sql.capture(), any(SqlParameterSource.class), eq(Long.class));
        return sql.getAllValues().stream().filter(s -> s.contains(table)).findFirst().orElseThrow();
    }

    @Test
    void callerWithoutPermissionGetsDeniedAndNoQueryRuns() {
        denyEverything();

        Map<String, MetricResult> metrics = service.compute(tenantId, caller, institutionId);

        assertThat(metrics).hasSize(30);
        assertThat(metrics.values()).allMatch(m -> "DENIED".equals(m.status()) && m.value() == null);
        verifyNoInteractions(jdbc);
    }

    @Test
    void departmentCallerWithoutPermissionGetsDeniedAndNoQueryRuns() {
        departmentCaller();
        denyEverything();

        assertThat(service.compute(tenantId, caller, institutionId).values()).allMatch(m -> "DENIED".equals(m.status()));
        verifyNoInteractions(jdbc);
    }

    @Test
    void actionsTheActiveRoleWasNeverGrantedAreRefusedWithoutAFullCheckAndGrantsAloneNeverAllow() {
        UUID assignment = UUID.randomUUID();
        TenantContext.set(tenantId, null, null, "LIST", Set.of(institutionId), "SCHOOL_LIBRARIAN", ScopeType.INSTITUTION, assignment, false);
        when(jdbc.queryForList(contains("role_action"), any(SqlParameterSource.class), eq(String.class)))
                .thenReturn(List.of("BOOK_ISSUE_RETURN", "FINE_COLLECT"));
        doThrow(new AccessDeniedException("denied")).when(permissions).authorize(any(), eq("FINE_COLLECT"), any(), any());

        Map<String, MetricResult> metrics = service.compute(tenantId, caller, institutionId);

        assertThat(metrics.get("booksOverdue").value()).isEqualTo(2L);
        assertThat(metrics.get("libraryFinesDue").status()).isEqualTo("DENIED");
        assertThat(metrics.get("usersActive").status()).isEqualTo("DENIED");
        verify(permissions, never()).authorize(any(), eq("USER_VIEW"), any(), any());
        verify(permissions, times(1)).authorize(any(), eq("BOOK_ISSUE_RETURN"), any(), any());
    }

    @Test
    void returnsTheAgreedShapes() {
        assertThat(one("feesCollectedToday").value()).isEqualTo(Map.of("amount", new BigDecimal("750.00"), "count", 2L));
        assertThat(one("payrollStatus").value()).isEqualTo(Map.of("month", "2026-11", "status", "LOCKED"));
        assertThat(one("upcomingExams").value()).isEqualTo(Map.of("count", 2L, "nextName", "Mid Term", "nextDate", "2027-01-04"));
        assertThat(one("transportSeats").value()).isEqualTo(Map.of("allocated", 2L, "capacity", 2L));
        assertThat(one("studentsAtRisk").value()).isEqualTo(Map.of("attendance", 2L, "academic", 2L));
        assertThat(one("certificateRequestsOpen").value()).isEqualTo(5L);
        assertThat(one("noSuchKey")).isNull();
    }

    @Test
    void payrollWithNoRunYetIsAnEmptyAnswerNotAnError() {
        when(jdbc.queryForList(contains("payroll_run"), any(SqlParameterSource.class))).thenReturn(List.of());

        MetricResult result = one("payrollStatus");

        assertThat(result.status()).isEqualTo("SUCCESS");
        assertThat((Map<?, ?>) result.value()).hasSize(2).allSatisfy((key, value) -> assertThat(value).isNull());
    }

    @Test
    void institutionCallerIsLimitedInSqlWhereRowSecurityIsTenantOnly() {
        service.compute(tenantId, caller, institutionId);

        assertThat(countSql("app.staff_document")).contains("sa.institution_id=:institutionId");
        assertThat(countSql("accreditation_evidence_map")).contains("d.institution_id=:institutionId");
        verify(jdbc).queryForMap(org.mockito.ArgumentMatchers.argThat((String sql) -> sql.contains("app.user_account ua")
                && sql.contains("ura.institution_id=:institutionId")), any(SqlParameterSource.class));
    }

    @Test
    void callerOfSeveralInstitutionsIsLimitedToThatList() {
        UUID second = UUID.randomUUID();
        TenantContext.set(tenantId, null, null, "LIST", Set.of(institutionId, second), "HR_MANAGER", ScopeType.INSTITUTION);

        service.computeMetric(tenantId, caller, null, "staffDocumentsToVerify");

        ArgumentCaptor<SqlParameterSource> params = ArgumentCaptor.forClass(SqlParameterSource.class);
        verify(jdbc).queryForObject(contains("sa.institution_id IN (:institutionIds)"), params.capture(), eq(Long.class));
        assertThat(params.getValue().getValue("institutionIds")).isEqualTo(Set.of(institutionId, second));
    }

    @Test
    void dataRequestsHaveNoInstitutionSoOnlyATenantWideCallerGetsThem() {
        assertThat(one("dataRequestsOpen").status()).isEqualTo("DENIED");
        verifyNoInteractions(jdbc);

        tenantCaller("DATA_PROTECTION_CONTACT");
        assertThat(one("dataRequestsOpen").value()).isEqualTo(5L);
    }

    @Test
    void tenantWideCallerSeesUsersOfEveryInstitution() {
        tenantCaller("UNIVERSITY_ADMIN");

        assertThat(one("usersActive").value()).isEqualTo(2L);
        verify(jdbc).queryForMap(org.mockito.ArgumentMatchers.argThat((String sql) -> sql.contains("app.user_account ua")
                && !sql.contains("institution_id")), any(SqlParameterSource.class));
        verify(permissions).authorize(any(), eq("USER_VIEW"), eq(RbacScope.tenant()), any());
    }

    @Test
    void departmentFiguresAreCheckedAndCountedForTheHodsOwnDepartmentOnly() {
        departmentCaller();

        Map<String, MetricResult> metrics = service.compute(tenantId, caller, institutionId);

        assertThat(metrics.get("departmentFaculty").value()).isEqualTo(5L);
        assertThat(metrics.get("departmentSubjects").value()).isEqualTo(5L);
        assertThat(metrics.get("departmentAttendanceToday").value())
                .isEqualTo(Map.of("present", 2L, "absent", 2L, "onLeave", 2L, "marked", 2L));
        assertThat(metrics.get("usersActive").status()).isEqualTo("DENIED");
        verify(permissions, atLeastOnce()).authorize(any(), eq("SUBJECT_ALLOCATE"),
                eq(RbacScope.department(institutionId, departmentId)), any());
        ArgumentCaptor<SqlParameterSource> params = ArgumentCaptor.forClass(SqlParameterSource.class);
        verify(jdbc).queryForObject(contains("sa.department_id=:departmentId"), params.capture(), eq(Long.class));
        assertThat(params.getValue().getValue("departmentId")).isEqualTo(departmentId);
        assertThat(params.getValue().getValue("departmentInstitutionId")).isEqualTo(institutionId);
    }

    @Test
    void departmentFiguresAreDeniedToAnInstitutionRoleEvenWithTheSameAction() {
        assertThat(one("departmentFaculty").status()).isEqualTo("DENIED");
        assertThat(one("departmentAttendanceToday").status()).isEqualTo("DENIED");
        verifyNoInteractions(jdbc);
    }

    @Test
    void oneFailingFigureDoesNotBreakTheOthers() {
        when(jdbc.queryForMap(contains("book_circulation"), any(SqlParameterSource.class)))
                .thenThrow(new IllegalStateException("table unavailable"));

        Map<String, MetricResult> metrics = service.compute(tenantId, caller, institutionId);

        assertThat(metrics.get("booksOverdue").status()).isEqualTo("ERROR");
        assertThat(metrics.get("booksIssuedToday").status()).isEqualTo("ERROR");
        assertThat(metrics.get("bookReservations").status()).isEqualTo("SUCCESS");
        assertThat(metrics.get("usersActive").status()).isEqualTo("SUCCESS");
        verify(jdbc, times(1)).queryForMap(contains("book_circulation"), any(SqlParameterSource.class));
    }

    @Test
    void figuresWithNoDataBehindThemAreLeftOutInsteadOfShowingZero() {
        when(jdbc.queryForMap(contains("app.risk_flag"), any(SqlParameterSource.class)))
                .thenReturn(Map.of("assessed", 0L, "attendance", 0L, "academic", 0L));
        when(jdbc.queryForMap(contains("driver_user_id"), any(SqlParameterSource.class)))
                .thenReturn(Map.of("mine", 0L, "linked", 0L));
        when(jdbc.queryForMap(contains("app.grievance_case"), any(SqlParameterSource.class)))
                .thenReturn(Map.of("readable", 0L, "items", 0L));

        assertThat(service.compute(tenantId, caller, institutionId))
                .doesNotContainKeys("studentsAtRisk", "myRoutes", "grievancesOpen");
        assertThat(one("studentsAtRisk").status()).isEqualTo("ERROR");
    }

    @Test
    void teacherCountsAtRiskStudentsOfOwnClassesOnly() {
        institutionCaller("CLASS_TEACHER");
        one("studentsAtRisk");
        verify(jdbc).queryForMap(contains("class_teacher_user_id=:userId"), any(SqlParameterSource.class));
    }

    @Test
    void qualityOfficerSeesOnlyQualityItemsRaisedByOthers() {
        tenantCaller("QUALITY_ASSURANCE_OFFICER");
        one("governanceItemsPending");
        assertThat(countSql("governance_item")).contains("area='QUALITY'").contains("submitted_by<>:userId");
    }

    @Test
    void ownerSummaryMergesRoleFiguresIntoTheSummaryAndTheSingleMetric() {
        OwnerSummaryService summary = new OwnerSummaryService(jdbc, permissions);

        assertThat(summary.compute(tenantId, caller, 0L).metrics()).containsKeys("students", "booksOverdue", "usersActive");
        assertThat(summary.computeMetric(tenantId, caller, "booksOverdue").value()).isEqualTo(2L);
        assertThat(summary.computeMetric(tenantId, caller, "noSuchKey").status()).isEqualTo("ERROR");
    }
}
