package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.YearMonth;
import java.time.LocalDate;
import java.sql.Date;
import org.mockito.ArgumentCaptor;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.RowMapper;

import com.edu360.api.attendance.PayrollAttendanceReadPort;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.rbac.PermissionEvaluatorService;

@ExtendWith(MockitoExtension.class)
class PayrollOrchestrationServiceTest {
    @Mock org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Mock PayrollOwnerAccessGuard access;
    @Mock PayrollAttendanceReadPort attendance;
    @Mock PayrollLeaveReadPort leave;
    @Mock InstitutionWorkingDayReadPort calendar;
    @Mock PayrollCalculationService calculator;
    @Mock PayrollSensitiveAccessAudit salaryAudit;
    @InjectMocks PayrollOrchestrationService service;

    @Test
    @DisplayName("Repeated draft creation for an institution and month returns the existing run without rebuilding lines")
    void draftCreationIsIdempotentPerInstitutionMonth() {
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), actor = UUID.randomUUID(), run = UUID.randomUUID();
        YearMonth month = YearMonth.of(2026, 11);
        TenantPrincipal principal = new TenantPrincipal(tenant, actor, null, null, false);
        when(jdbc.update(anyString(), eq(tenant), any(UUID.class), eq(institution), eq(month.atDay(1)), eq(actor)))
                .thenReturn(0);
        when(jdbc.queryForObject(contains("SELECT payroll_run_id"), eq(UUID.class),
                eq(tenant), eq(institution), eq(month.atDay(1)))).thenReturn(run);
        when(jdbc.queryForObject(contains("SELECT status"), eq(String.class), eq(tenant), eq(run)))
                .thenReturn("DRAFT");
        when(jdbc.query(anyString(), any(RowMapper.class), eq(actor), eq(tenant), eq(run))).thenReturn(List.of());

        var preview = service.createDraft(tenant, principal, institution, month);

        assertEquals(run, preview.payrollRunId());
        assertEquals("DRAFT", preview.status());
        assertEquals(0, preview.lines().size());
        verify(attendance, never()).forMonth(any(), any(), any(), any());
        verify(leave, never()).forMonth(any(), any(), any());
        verify(calendar, never()).workingDays(any(), any(), any(), any());
    }

    @Test
    @DisplayName("BLK-08: a payroll draft for a month that has not ended is refused before any line is built")
    void draftRefusedBeforeMonthEnds() {
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), actor = UUID.randomUUID();
        YearMonth futureMonth = YearMonth.now(java.time.ZoneId.of("Asia/Kolkata")).plusMonths(1);
        TenantPrincipal principal = new TenantPrincipal(tenant, actor, null, null, false);

        var ex = org.junit.jupiter.api.Assertions.assertThrows(
                com.edu360.api.exception.BusinessRuleViolationException.class,
                () -> service.createDraft(tenant, principal, institution, futureMonth));
        assertTrue(ex.getMessage().contains("after the month has ended"));

        // Nothing is created or read when the month has not ended yet.
        verify(jdbc, never()).update(anyString(), any(), any(), any(), any(), any());
        verify(calendar, never()).workingDays(any(), any(), any(), any());
    }
}
