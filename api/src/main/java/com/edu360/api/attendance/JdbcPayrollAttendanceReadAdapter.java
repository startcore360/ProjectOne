package com.edu360.api.attendance;

import java.time.YearMonth;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** C6 monthly day-count read port; approved correction revisions supersede the base daily status. */
@Repository
public class JdbcPayrollAttendanceReadAdapter implements PayrollAttendanceReadPort {
    private final JdbcTemplate jdbc;
    public JdbcPayrollAttendanceReadAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    @Transactional(readOnly = true)
    public MonthlyAttendanceDays forMonth(UUID tenantId, UUID institutionId, UUID staffUserId, YearMonth month) {
        return jdbc.query("""
            SELECT count(*) FILTER (WHERE effective_status IN ('PRESENT','LATE')) AS present_days,
                   count(*) FILTER (WHERE effective_status='HALF_DAY') AS half_days,
                   count(*) FILTER (WHERE effective_status='ON_LEAVE') AS leave_days,
                   count(*) FILTER (WHERE effective_status='ABSENT') AS absent_days
              FROM (
                SELECT d.staff_daily_attendance_id,
                       COALESCE(revision.status,d.status) AS effective_status
                  FROM app.staff_daily_attendance d
                  LEFT JOIN LATERAL (
                    SELECT r.status FROM app.staff_daily_attendance_revision r
                     WHERE r.tenant_id=d.tenant_id AND r.daily_attendance_id=d.staff_daily_attendance_id
                     ORDER BY r.revision_no DESC LIMIT 1
                  ) revision ON true
                 WHERE d.tenant_id=? AND d.institution_id=? AND d.staff_user_id=?
                   AND d.attendance_date>=? AND d.attendance_date<?
              ) days
            """, rs -> {
                rs.next();
                return new MonthlyAttendanceDays(rs.getInt("present_days"), rs.getInt("half_days"),
                        rs.getInt("leave_days"), rs.getInt("absent_days"));
            }, tenantId, institutionId, staffUserId, month.atDay(1), month.plusMonths(1).atDay(1));
    }
}
