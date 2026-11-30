package com.edu360.api.attendance;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** C7 read port for absent/on-leave staff on a given institution day. */
@Repository
public class JdbcSubstitutePlanningAttendanceReadAdapter implements SubstitutePlanningAttendanceReadPort {
    private final JdbcTemplate jdbc;
    public JdbcSubstitutePlanningAttendanceReadAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    @Transactional(readOnly = true)
    public List<StaffAway> staffAwayOn(UUID tenantId, UUID institutionId, LocalDate date) {
        return jdbc.query("""
            SELECT d.staff_user_id,p.full_name,COALESCE(dept.department_name,'') AS department_name,
                   COALESCE(revision.status,d.status) AS effective_status
              FROM app.staff_daily_attendance d
              JOIN app.staff_profile p ON p.tenant_id=d.tenant_id AND p.user_account_id=d.staff_user_id
              LEFT JOIN LATERAL (
                SELECT assignment.department_id FROM app.staff_assignment assignment
                 WHERE assignment.tenant_id=p.tenant_id AND assignment.staff_profile_id=p.staff_profile_id
                   AND assignment.institution_id=d.institution_id AND assignment.status='ACTIVE'
                 ORDER BY assignment.effective_from DESC LIMIT 1
              ) a ON true
              LEFT JOIN app.department dept ON dept.tenant_id=d.tenant_id AND dept.institution_id=d.institution_id
                   AND dept.department_id=a.department_id
              LEFT JOIN LATERAL (
                SELECT r.status FROM app.staff_daily_attendance_revision r
                 WHERE r.tenant_id=d.tenant_id AND r.daily_attendance_id=d.staff_daily_attendance_id
                 ORDER BY r.revision_no DESC LIMIT 1
              ) revision ON true
             WHERE d.tenant_id=? AND d.institution_id=? AND d.attendance_date=?
               AND COALESCE(revision.status,d.status) IN ('ABSENT','ON_LEAVE')
             ORDER BY p.full_name
            """, (rs,n) -> new StaffAway(rs.getObject("staff_user_id",UUID.class),
                    rs.getString("full_name"),rs.getString("department_name"),rs.getString("effective_status")),
                tenantId, institutionId, date);
    }
}
