package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.academic.calculator.AttendancePercentageCalculator;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;

class AttendanceServiceBlk02Test {

    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID section = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, UUID.randomUUID(), null, "Teacher", false);

    private AttendanceService service(JdbcTemplate jdbc) {
        return new AttendanceService(jdbc, mock(PermissionEvaluatorService.class), mock(AttendancePercentageCalculator.class));
    }

    @Test
    void refusesAFutureDateBeforeTouchingTheDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        assertThatThrownBy(() -> service(jdbc).createSession(tenant, actor, institution, section, null, null, null,
                LocalDate.now().plusDays(1), "DAILY", false, null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("future");
    }

    @Test
    void refusesAWeeklyOffDay() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(contains("weekly_off_rule"), eq(Integer.class), any(), any(), any(), any(), any()))
                .thenReturn(1);
        assertThatThrownBy(() -> service(jdbc).createSession(tenant, actor, institution, section, null, null, null,
                LocalDate.now().minusDays(1), "DAILY", false, null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("weekly off");
    }

    @Test
    void refusesAHoliday() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        lenient().when(jdbc.queryForObject(contains("weekly_off_rule"), eq(Integer.class), any(), any(), any(), any(), any()))
                .thenReturn(0);
        when(jdbc.queryForObject(contains("academic_calendar_event"), eq(Integer.class), any(), any(), any(), any()))
                .thenReturn(1);
        assertThatThrownBy(() -> service(jdbc).createSession(tenant, actor, institution, section, null, null, null,
                LocalDate.now().minusDays(1), "DAILY", false, null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("holiday");
    }

    @Test
    void passesTheDateGuardOnAnOrdinaryPastWorkingDay() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(contains("weekly_off_rule"), eq(Integer.class), any(), any(), any(), any(), any()))
                .thenReturn(0);
        when(jdbc.queryForObject(contains("academic_calendar_event"), eq(Integer.class), any(), any(), any(), any()))
                .thenReturn(0);
        // academicSessionForScope returns null here, so the guard passes and the next step raises the
        // "no active section" error - proving the date guard itself did not block a valid working day.
        assertThatThrownBy(() -> service(jdbc).createSession(tenant, actor, institution, section, null, null, null,
                LocalDate.now().minusDays(1), "DAILY", false, null))
                .hasMessageContaining("Active section");
        assertThatCode(() -> { }).doesNotThrowAnyException();
    }
}
