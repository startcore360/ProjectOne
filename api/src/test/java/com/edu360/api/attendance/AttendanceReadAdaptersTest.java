package com.edu360.api.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;

class AttendanceReadAdaptersTest {
    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID staff = UUID.randomUUID();

    @Test
    @SuppressWarnings({"unchecked","rawtypes"})
    void payrollPortReturnsMonthlyDaysFromTenantInstitutionScopedQuery() {
        JdbcTemplate jdbc = org.mockito.Mockito.mock(JdbcTemplate.class);
        doReturn(new PayrollAttendanceReadPort.MonthlyAttendanceDays(20,1,2,1))
                .when(jdbc).query(anyString(), any(ResultSetExtractor.class), any(Object[].class));
        var result = new JdbcPayrollAttendanceReadAdapter(jdbc).forMonth(tenant,institution,staff,YearMonth.of(2026,11));
        assertThat(result.presentDays()).isEqualTo(20);
        assertThat(result.halfDays()).isEqualTo(1);
        assertThat(result.approvedLeaveDays()).isEqualTo(2);
        assertThat(result.absentWithoutLeaveDays()).isEqualTo(1);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(ResultSetExtractor.class), any(Object[].class));
        assertThat(sql.getValue()).contains("d.tenant_id=? AND d.institution_id=? AND d.staff_user_id=?");
        assertThat(sql.getValue()).contains("staff_daily_attendance_revision");
    }

    @Test
    @SuppressWarnings({"unchecked","rawtypes"})
    void substitutePortReturnsOnlyAbsentAndLeaveRowsWithinInstitutionScope() {
        JdbcTemplate jdbc = org.mockito.Mockito.mock(JdbcTemplate.class);
        var expected = List.of(new SubstitutePlanningAttendanceReadPort.StaffAway(
                staff,"Faculty Member","Science","ON_LEAVE"));
        doReturn(expected).when(jdbc).query(anyString(), any(RowMapper.class), any(Object[].class));
        var result = new JdbcSubstitutePlanningAttendanceReadAdapter(jdbc)
                .staffAwayOn(tenant,institution,LocalDate.of(2026,11,30));
        assertThat(result).containsExactlyElementsOf(expected);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class), any(Object[].class));
        assertThat(sql.getValue()).contains("d.tenant_id=? AND d.institution_id=? AND d.attendance_date=?");
        assertThat(sql.getValue()).contains("IN ('ABSENT','ON_LEAVE')");
    }

    @Test
    @SuppressWarnings({"unchecked","rawtypes"})
    void principalPortReturnsDashboardCountsAndConstrainsBothScopes() {
        JdbcTemplate jdbc = org.mockito.Mockito.mock(JdbcTemplate.class);
        doReturn(new PrincipalAttendanceDashboardReadPort.DashboardCounts(1,2,3,4,5))
                .when(jdbc).query(anyString(), any(ResultSetExtractor.class), any(Object[].class));
        var result = new JdbcPrincipalAttendanceDashboardReadAdapter(jdbc)
                .countsFor(tenant,institution,LocalDate.of(2026,11,30));
        assertThat(result).isEqualTo(new PrincipalAttendanceDashboardReadPort.DashboardCounts(1,2,3,4,5));
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(ResultSetExtractor.class), any(Object[].class));
        assertThat(sql.getValue()).contains("d.tenant_id=? AND d.institution_id=? AND d.attendance_date=?");
        assertThat(sql.getValue()).contains("staff_daily_attendance_revision");
    }
}
