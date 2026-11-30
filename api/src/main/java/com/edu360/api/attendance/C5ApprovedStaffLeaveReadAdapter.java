package com.edu360.api.attendance;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Reads only approved C5 staff leave requests; does not create or update leave records. */
@Repository
public class C5ApprovedStaffLeaveReadAdapter implements ApprovedStaffLeaveReadPort {
    private final JdbcTemplate jdbc;

    public C5ApprovedStaffLeaveReadAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    @Transactional(readOnly = true)
    public boolean hasApprovedLeave(UUID tenantId, UUID institutionId, UUID staffUserId, LocalDate date) {
        Boolean result = jdbc.queryForObject("""
            SELECT EXISTS (
                SELECT 1
                  FROM app.leave_request request
                  JOIN app.staff_profile profile
                    ON profile.tenant_id=request.tenant_id
                   AND profile.staff_profile_id=request.for_staff_profile_id
                 WHERE request.tenant_id=? AND request.institution_id=?
                   AND profile.user_account_id=? AND request.status='APPROVED'
                   AND request.start_date<=? AND request.end_date>=?
            )
            """, Boolean.class, tenantId, institutionId, staffUserId, date, date);
        return Boolean.TRUE.equals(result);
    }
}
