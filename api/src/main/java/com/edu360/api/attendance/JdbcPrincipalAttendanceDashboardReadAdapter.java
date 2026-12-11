package com.edu360.api.attendance;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** C9 Principal counts, including staff with no daily row yet; tenant/institution constrained. */
@Repository
public class JdbcPrincipalAttendanceDashboardReadAdapter implements PrincipalAttendanceDashboardReadPort {
    private final JdbcTemplate jdbc;
    public JdbcPrincipalAttendanceDashboardReadAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    @Transactional(readOnly = true)
    public DashboardCounts countsFor(UUID tenantId, UUID institutionId, LocalDate date) {
        return jdbc.query("""
            WITH day_rows AS (
              SELECT d.staff_user_id,COALESCE(revision.status,d.status) AS effective_status
                FROM app.staff_daily_attendance d
                LEFT JOIN LATERAL (
                  SELECT r.status FROM app.staff_daily_attendance_revision r
                   WHERE r.tenant_id=d.tenant_id AND r.daily_attendance_id=d.staff_daily_attendance_id
                   ORDER BY r.revision_no DESC LIMIT 1
                ) revision ON true
               WHERE d.tenant_id=? AND d.institution_id=? AND d.attendance_date=?
            ), expected AS (
              SELECT DISTINCT p.user_account_id
                FROM app.staff_profile p
                JOIN app.staff_assignment a ON a.tenant_id=p.tenant_id AND a.staff_profile_id=p.staff_profile_id
               WHERE p.tenant_id=? AND a.institution_id=? AND a.status='ACTIVE'
                 AND p.employment_status='ACTIVE' AND p.user_account_id IS NOT NULL
                 AND (p.joined_on IS NULL OR p.joined_on<=?)
                 AND (p.left_on IS NULL OR p.left_on>=?)
            )
            SELECT count(*) FILTER (WHERE day_rows.effective_status='PRESENT') AS present_count,
                   count(*) FILTER (WHERE day_rows.effective_status='LATE') AS late_count,
                   count(*) FILTER (WHERE day_rows.effective_status='ABSENT') AS absent_count,
                   count(*) FILTER (WHERE day_rows.effective_status='ON_LEAVE') AS leave_count,
                   (SELECT count(*) FROM expected e
                     WHERE NOT EXISTS (SELECT 1 FROM day_rows d WHERE d.staff_user_id=e.user_account_id)
                       AND NOT EXISTS (
                         SELECT 1 FROM app.leave_request lr JOIN app.staff_profile sp
                           ON sp.tenant_id=lr.tenant_id AND sp.staff_profile_id=lr.for_staff_profile_id
                          WHERE lr.tenant_id=? AND lr.institution_id=? AND sp.user_account_id=e.user_account_id
                            AND lr.status='APPROVED' AND lr.start_date<=? AND lr.end_date>=?)
                       AND NOT (extract(isodow FROM ?::date)=7 AND NOT EXISTS (
                            SELECT 1 FROM app.staff_attendance_rule default_rule
                             WHERE default_rule.tenant_id=? AND default_rule.institution_id=?
                               AND default_rule.effective_from<=? AND (default_rule.effective_to IS NULL OR default_rule.effective_to>=?)))
                       AND NOT EXISTS (
                         SELECT 1 FROM app.staff_attendance_rule rule
                          WHERE rule.tenant_id=? AND rule.institution_id=?
                            AND rule.effective_from<=? AND (rule.effective_to IS NULL OR rule.effective_to>=?)
                            AND (extract(isodow FROM ?::date)::smallint=ANY(rule.weekly_off_days)
                              OR (rule.alternate_saturday_off
                                  AND extract(isodow FROM ?::date)=6
                                  AND mod(((?::date-rule.alternate_saturday_anchor)/7),2)=1))
                       )
                       AND NOT EXISTS (
                         SELECT 1 FROM app.academic_calendar_event ev
                          WHERE ev.tenant_id=? AND (ev.institution_id=? OR (ev.institution_id IS NULL AND ev.source_level='UNIVERSITY'))
                            AND ev.event_type IN ('LOCAL_HOLIDAY','UNIVERSITY_HOLIDAY')
                            AND ev.start_date<=? AND ev.end_date>=?)
                   ) AS not_yet_in
              FROM day_rows
            """, rs -> {
                rs.next();
                return new DashboardCounts(rs.getInt("present_count"),rs.getInt("late_count"),rs.getInt("absent_count"),
                        rs.getInt("leave_count"),rs.getInt("not_yet_in"));
            }, tenantId,institutionId,date,tenantId,institutionId,date,date,
                tenantId,institutionId,date,date,date,tenantId,institutionId,date,date,
                tenantId,institutionId,date,date,date,date,date,tenantId,institutionId,date,date);
    }
}
