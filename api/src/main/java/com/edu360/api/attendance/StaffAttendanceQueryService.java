package com.edu360.api.attendance;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Register and month-report reads; all data is tenant/institution scoped and correction-aware. */
@Service
public class StaffAttendanceQueryService {
    private final JdbcTemplate jdbc;
    private final PrincipalAttendanceDashboardReadPort dashboard;
    private final SubstitutePlanningAttendanceReadPort substitutes;
    private final PayrollAttendanceReadPort payroll;

    public StaffAttendanceQueryService(JdbcTemplate jdbc, PrincipalAttendanceDashboardReadPort dashboard,
            SubstitutePlanningAttendanceReadPort substitutes, PayrollAttendanceReadPort payroll) {
        this.jdbc=jdbc; this.dashboard=dashboard; this.substitutes=substitutes; this.payroll=payroll;
    }

    @Transactional(readOnly = true)
    public Register register(UUID tenantId, UUID institutionId, LocalDate date) {
        List<RegisterRow> rows = jdbc.query("""
            SELECT p.full_name,COALESCE(staff_scope.department_name,'') AS department_or_class,
                   COALESCE(revision.status,d.status) AS status,
                   COALESCE(revision.check_in_at,d.check_in_at) AS check_in_at,
                   COALESCE(revision.check_out_at,d.check_out_at) AS check_out_at,
                   COALESCE(revision.worked_minutes,d.worked_minutes) AS worked_minutes
              FROM app.staff_daily_attendance d
              JOIN app.staff_profile p ON p.tenant_id=d.tenant_id AND p.user_account_id=d.staff_user_id
              LEFT JOIN LATERAL (
                SELECT dept.department_name FROM app.staff_assignment assignment
                  LEFT JOIN app.department dept ON dept.tenant_id=assignment.tenant_id AND dept.institution_id=assignment.institution_id AND dept.department_id=assignment.department_id
                 WHERE assignment.tenant_id=d.tenant_id AND assignment.staff_profile_id=p.staff_profile_id
                   AND assignment.institution_id=d.institution_id AND assignment.status='ACTIVE'
                 ORDER BY assignment.effective_from DESC LIMIT 1
              ) staff_scope ON true
              LEFT JOIN LATERAL (
                SELECT r.status,r.check_in_at,r.check_out_at,r.worked_minutes
                  FROM app.staff_daily_attendance_revision r
                 WHERE r.tenant_id=d.tenant_id AND r.daily_attendance_id=d.staff_daily_attendance_id
                 ORDER BY r.revision_no DESC LIMIT 1
              ) revision ON true
             WHERE d.tenant_id=? AND d.institution_id=? AND d.attendance_date=?
             ORDER BY p.full_name
            """, (rs,n) -> new RegisterRow(rs.getString("full_name"),rs.getString("department_or_class"),rs.getString("status"),
                    rs.getObject("check_in_at",java.time.OffsetDateTime.class)==null?null:rs.getObject("check_in_at",java.time.OffsetDateTime.class).toInstant(),
                    rs.getObject("check_out_at",java.time.OffsetDateTime.class)==null?null:rs.getObject("check_out_at",java.time.OffsetDateTime.class).toInstant(),
                    rs.getInt("worked_minutes")),tenantId,institutionId,date);
        return new Register(date, dashboard.countsFor(tenantId,institutionId,date), rows);
    }

    @Transactional(readOnly = true)
    public PrincipalAttendanceDashboardReadPort.DashboardCounts dashboardCounts(
            UUID tenantId, UUID institutionId, LocalDate date) {
        return dashboard.countsFor(tenantId,institutionId,date);
    }

    @Transactional(readOnly = true)
    public List<MonthlyRow> report(UUID tenantId, UUID institutionId, YearMonth month) {
        return jdbc.query("""
            SELECT p.full_name,
                   count(*) FILTER (WHERE effective_status IN ('PRESENT','LATE')) AS present_days,
                   count(*) FILTER (WHERE effective_status='HALF_DAY') AS half_days,
                   count(*) FILTER (WHERE effective_status='ON_LEAVE') AS leave_days,
                   count(*) FILTER (WHERE effective_status='ABSENT') AS absent_days
              FROM (
                SELECT d.tenant_id,d.staff_user_id,
                       COALESCE(revision.status,d.status) AS effective_status
                  FROM app.staff_daily_attendance d
                  LEFT JOIN LATERAL (
                    SELECT r.status FROM app.staff_daily_attendance_revision r
                     WHERE r.tenant_id=d.tenant_id AND r.daily_attendance_id=d.staff_daily_attendance_id
                     ORDER BY r.revision_no DESC LIMIT 1
                  ) revision ON true
                 WHERE d.tenant_id=? AND d.institution_id=?
                   AND d.attendance_date>=? AND d.attendance_date<?
              ) days
              JOIN app.staff_profile p ON p.tenant_id=days.tenant_id AND p.user_account_id=days.staff_user_id
             GROUP BY p.user_account_id,p.full_name ORDER BY p.full_name
            """, (rs,n) -> new MonthlyRow(rs.getString("full_name"),rs.getInt("present_days"),
                    rs.getInt("half_days"),rs.getInt("leave_days"),rs.getInt("absent_days")),
                tenantId,institutionId,month.atDay(1),month.plusMonths(1).atDay(1));
    }

    public List<SubstitutePlanningAttendanceReadPort.StaffAway> substituteNeeds(
            UUID tenantId, UUID institutionId, LocalDate date) {
        return substitutes.staffAwayOn(tenantId,institutionId,date);
    }

    public PayrollAttendanceReadPort.MonthlyAttendanceDays payrollDays(
            UUID tenantId, UUID institutionId, UUID staffUserId, YearMonth month) {
        return payroll.forMonth(tenantId,institutionId,staffUserId,month);
    }

    public byte[] csv(UUID tenantId, UUID institutionId, YearMonth month) {
        StringBuilder csv = new StringBuilder("Staff,Present days,Half days,Approved leave days,Absent without leave days\r\n");
        for (MonthlyRow row : report(tenantId,institutionId,month)) {
            csv.append(quote(row.staffName())).append(',').append(row.presentDays()).append(',')
                .append(row.halfDays()).append(',').append(row.leaveDays()).append(',')
                .append(row.absentDays()).append("\r\n");
        }
        return csv.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String quote(String value) { return "\"" + (value == null ? "" : value.replace("\"", "\"\"")) + "\""; }
    public record Register(LocalDate date, PrincipalAttendanceDashboardReadPort.DashboardCounts counts,
            List<RegisterRow> rows) {}
    public record RegisterRow(String staffName, String departmentOrClass, String status, java.time.Instant checkInAt,
            java.time.Instant checkOutAt, int workedMinutes) {}
    public record MonthlyRow(String staffName, int presentDays, int halfDays, int leaveDays, int absentDays) {}
}
