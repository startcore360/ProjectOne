package com.edu360.api.attendance;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * WHAT: one staff member's daily attendance totals for the last twelve months, for their record page.
 * HOW: same action as the institution attendance register (STAFF_ATTENDANCE_CHECKIN_REVIEW) on the
 * institution of the person's active assignment; a correction revision overrides the original status.
 * WHY: the monthly report covers a whole institution and carries no staff id.
 */
@RestController
@RequiredArgsConstructor
public class StaffAttendanceHistoryController {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;

    @GetMapping({"/v1/tenants/{tenantId}/staff/{staffProfileId}/attendance-history",
            "/api/tenants/{tenantId}/staff/{staffProfileId}/attendance-history"})
    @Transactional(readOnly = true)
    public Map<String, Object> history(@PathVariable UUID tenantId, @PathVariable UUID staffProfileId, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal p) || !tenantId.equals(p.tenantId())) {
            throw new AccessDeniedException("Tenant authentication required.");
        }
        List<Map<String, Object>> assignment = jdbc.queryForList("""
                SELECT a.institution_id, s.user_account_id
                  FROM app.staff_profile s
                  JOIN app.staff_assignment a ON a.tenant_id=s.tenant_id AND a.staff_profile_id=s.staff_profile_id
                 WHERE s.tenant_id=? AND s.staff_profile_id=? AND a.status='ACTIVE' AND a.institution_id IS NOT NULL
                 ORDER BY a.effective_from DESC LIMIT 1
                """, tenantId, staffProfileId);
        if (assignment.isEmpty()) throw new ResourceNotFoundException("This staff member has no active assignment.");
        UUID institutionId = (UUID) assignment.get(0).get("institution_id");
        UUID userId = (UUID) assignment.get(0).get("user_account_id");
        RbacPrincipal actor = new RbacPrincipal(tenantId, p.userAccountId());
        permissions.authorize(actor, "STAFF_ATTENDANCE_CHECKIN_REVIEW",
                permissions.targetScope(actor, institutionId, null), RbacTarget.NONE);

        List<Map<String, Object>> months = jdbc.queryForList("""
                SELECT to_char(d.attendance_date,'YYYY-MM') AS month,
                       count(*) FILTER (WHERE COALESCE(r.status,d.status) IN ('PRESENT','LATE','HALF_DAY','ON_LEAVE','ABSENT')) AS working,
                       count(*) FILTER (WHERE COALESCE(r.status,d.status) IN ('PRESENT','LATE')) AS present,
                       count(*) FILTER (WHERE COALESCE(r.status,d.status)='LATE') AS late,
                       count(*) FILTER (WHERE COALESCE(r.status,d.status)='HALF_DAY') AS half_day,
                       count(*) FILTER (WHERE COALESCE(r.status,d.status)='ON_LEAVE') AS on_leave,
                       count(*) FILTER (WHERE COALESCE(r.status,d.status)='ABSENT') AS absent
                  FROM app.staff_daily_attendance d
                  LEFT JOIN LATERAL (
                    SELECT x.status FROM app.staff_daily_attendance_revision x
                     WHERE x.tenant_id=d.tenant_id AND x.daily_attendance_id=d.staff_daily_attendance_id
                     ORDER BY x.revision_no DESC LIMIT 1
                  ) r ON true
                 WHERE d.tenant_id=? AND d.institution_id=? AND d.staff_user_id=?
                   AND d.attendance_date >= date_trunc('month', current_date) - interval '11 months'
                 GROUP BY 1 ORDER BY 1
                """, tenantId, institutionId, userId);
        return Map.of("months", months);
    }
}
