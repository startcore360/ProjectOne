package com.edu360.api.selfservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.approval.dto.ApprovalInboxResponseDto;
import com.edu360.api.attendance.PrincipalAttendanceDashboardReadPort;
import com.edu360.api.attendance.SubstitutePlanningAttendanceReadPort;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.TenantContext;

class OwnerSummaryServiceMetricCalculationTest {
    private final UUID tenantId = UUID.randomUUID();
    private final UUID institutionId = UUID.randomUUID();
    private final TenantPrincipal caller = new TenantPrincipal(tenantId, UUID.randomUUID(), UserType.STAFF, "Admin", false);
    private NamedParameterJdbcTemplate jdbc;
    private PrincipalAttendanceDashboardReadPort staffAttendance;
    private SubstitutePlanningAttendanceReadPort substitutes;
    private ApprovalInboxService approvals;
    private OwnerSummaryService service;

    @BeforeEach
    void setUp() {
        jdbc = mock(NamedParameterJdbcTemplate.class);
        staffAttendance = mock(PrincipalAttendanceDashboardReadPort.class);
        substitutes = mock(SubstitutePlanningAttendanceReadPort.class);
        approvals = mock(ApprovalInboxService.class);
        service = new OwnerSummaryService(jdbc, mock(PermissionEvaluatorService.class), staffAttendance, substitutes, approvals);
        TenantContext.set(tenantId, null, null, "LIST", Set.of(institutionId), "SCHOOL_ADMIN", ScopeType.INSTITUTION);
        when(jdbc.queryForObject(eq("SELECT CURRENT_DATE"), any(Map.class), eq(LocalDate.class))).thenReturn(LocalDate.of(2026, 11, 30));
        when(jdbc.queryForObject(any(String.class), any(SqlParameterSource.class), eq(Long.class))).thenReturn(6L);
        when(jdbc.queryForMap(any(String.class), any(SqlParameterSource.class))).thenReturn(Map.of(
                "present", 24L, "absent", 3L, "on_leave", 2L, "marked", 29L,
                "amount", new BigDecimal("12500"), "invoices", 4L));
        when(jdbc.queryForList(any(String.class), any(SqlParameterSource.class))).thenReturn(List.of(
                Map.of("month", "Jun 2026", "amount", new BigDecimal("10000")),
                Map.of("month", "Jul 2026", "amount", new BigDecimal("12500"))));
        when(staffAttendance.countsFor(eq(tenantId), eq(institutionId), eq(LocalDate.of(2026, 11, 30))))
                .thenReturn(new PrincipalAttendanceDashboardReadPort.DashboardCounts(20, 2, 3, 2, 4));
        when(substitutes.staffAwayOn(eq(tenantId), eq(institutionId), eq(LocalDate.of(2026, 11, 30))))
                .thenReturn(List.of(
                        new SubstitutePlanningAttendanceReadPort.StaffAway(UUID.randomUUID(), "Teacher A", "Science", "ON_LEAVE"),
                        new SubstitutePlanningAttendanceReadPort.StaffAway(UUID.randomUUID(), "Teacher B", "Maths", "ABSENT")));
        when(approvals.listPendingApprovals(eq(tenantId), eq(caller))).thenReturn(
                new ApprovalInboxResponseDto(List.of(), new ApprovalInboxResponseDto.PageInfoDto(7, 1, 0, 20)));
    }

    @AfterEach
    void clearContext() { TenantContext.clear(); }

    @Test
    void calculatesAdmissionsDocumentsAttendanceApprovalsResultsAndLeaveMetrics() {
        assertThat(service.computeMetric(tenantId, caller, "pendingAdmissions").value()).isEqualTo(6L);
        assertThat(service.computeMetric(tenantId, caller, "documentsPending").value()).isEqualTo(6L);
        assertThat(service.computeMetric(tenantId, caller, "pendingApprovals").value()).isEqualTo(7);
        assertThat(service.computeMetric(tenantId, caller, "resultsAwaitingApproval").value()).isEqualTo(6L);
        assertThat(service.computeMetric(tenantId, caller, "staffOnLeave").value()).isEqualTo(1L);
        assertThat(service.computeMetric(tenantId, caller, "substitutesNeededToday").value()).isEqualTo(2L);
    }

    @Test
    void usesC13PortForStaffAttendanceAndAttendanceTableForStudents() {
        var staff = service.computeMetric(tenantId, caller, "staffAttendanceToday");
        var students = service.computeMetric(tenantId, caller, "studentAttendanceToday");

        assertThat(staff.status()).isEqualTo("SUCCESS");
        assertThat(((Map<?, ?>) staff.value()).get("present")).isEqualTo(20);
        assertThat(((Map<?, ?>) staff.value()).get("late")).isEqualTo(2);
        assertThat(students.status()).isEqualTo("SUCCESS");
        assertThat(((Map<?, ?>) students.value()).get("present")).isEqualTo(24L);
        assertThat(((Map<?, ?>) students.value()).get("absent")).isEqualTo(3L);
    }

    @Test
    void staffCountUsesOnlyTheInstitutionIdsInTheActiveListScope() {
        UUID secondInstitutionId = UUID.randomUUID();
        TenantContext.set(tenantId, null, null, "LIST", Set.of(institutionId, secondInstitutionId),
                "COLLEGE_ADMIN", ScopeType.INSTITUTION);
        ArgumentCaptor<SqlParameterSource> parameters = ArgumentCaptor.forClass(SqlParameterSource.class);

        var result = service.computeMetric(tenantId, caller, "staff");

        assertThat(result.value()).isEqualTo(6L);
        verify(jdbc).queryForObject(org.mockito.ArgumentMatchers.contains("sa.institution_id IN (:institutionIds)"),
                parameters.capture(), eq(Long.class));
        assertThat((Set<UUID>) parameters.getValue().getValue("institutionIds"))
                .containsExactlyInAnyOrder(institutionId, secondInstitutionId);

        ArgumentCaptor<SqlParameterSource> admissionParameters = ArgumentCaptor.forClass(SqlParameterSource.class);
        service.computeMetric(tenantId, caller, "pendingAdmissions");
        verify(jdbc, org.mockito.Mockito.times(2)).queryForObject(org.mockito.ArgumentMatchers.contains("institution_id IN (:institutionIds)"),
                admissionParameters.capture(), eq(Long.class));
        assertThat((Set<UUID>) admissionParameters.getValue().getValue("institutionIds"))
                .containsExactlyInAnyOrder(institutionId, secondInstitutionId);
    }

    @Test
    void calculatesEachFeeMetricAndSixMonthTrendFromExistingFeeViews() {
        assertThat(service.computeMetric(tenantId, caller, "feesCollectedThisMonth").value())
                .isEqualTo(new BigDecimal("12500"));
        assertThat(((Map<?, ?>) service.computeMetric(tenantId, caller, "feesDueToday").value()).get("invoices")).isEqualTo(4L);
        assertThat(((Map<?, ?>) service.computeMetric(tenantId, caller, "overdueFees").value()).get("amount"))
                .isEqualTo(new BigDecimal("12500"));
        assertThat(service.computeMetric(tenantId, caller, "revenueTrend").value()).asList().hasSize(2);
        ArgumentCaptor<String> trendSql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(trendSql.capture(), any(SqlParameterSource.class));
        assertThat(trendSql.getValue()).contains("generate_series").contains("interval '5 months'");
    }
}
