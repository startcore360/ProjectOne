package com.edu360.api.selfservice;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({
        "/v1/tenants/{tenantId}/institutions/{institutionId}/staff-leave/away",
        "/api/tenants/{tenantId}/institutions/{institutionId}/staff-leave/away"
})
public class StaffLeaveCalendarController {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;

    public StaffLeaveCalendarController(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    @GetMapping
    public ResponseEntity<List<StaffAwayResponse>> away(
            @PathVariable UUID tenantId,
            @PathVariable UUID institutionId,
            @RequestParam LocalDate from,
            @RequestParam LocalDate through,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(defaultValue = "false") boolean classTeachersOnly,
            Authentication authentication) {
        TenantPrincipal principal = tenantPrincipal(tenantId, authentication);
        if (through.isBefore(from) || through.isAfter(from.plusMonths(3))) {
            throw new IllegalArgumentException("Choose a valid date range of up to three months. Contact your Admin if you need a wider report.");
        }
        permissions.authorize(new RbacPrincipal(tenantId, principal.userAccountId()), "STAFF_RECORD_VIEW",
                RbacScope.institution(institutionId), RbacTarget.NONE);
        return ResponseEntity.ok(jdbc.query("""
                SELECT sp.staff_profile_id,sp.full_name,sa.designation,lr.start_date,lr.end_date,
                       lr.document_file_id,fo.scan_status
                  FROM app.leave_request lr
                  JOIN app.staff_profile sp ON sp.tenant_id=lr.tenant_id
                   AND sp.staff_profile_id=lr.for_staff_profile_id
                  LEFT JOIN LATERAL (
                      SELECT a.designation,a.department_id FROM app.staff_assignment a
                       WHERE a.tenant_id=lr.tenant_id AND a.staff_profile_id=lr.for_staff_profile_id
                         AND a.institution_id=lr.institution_id AND a.status='ACTIVE'
                         AND a.effective_from<=lr.end_date
                         AND (a.effective_to IS NULL OR a.effective_to>=lr.start_date)
                       ORDER BY a.effective_from DESC LIMIT 1
                  ) sa ON true
                  LEFT JOIN app.file_object fo ON fo.tenant_id=lr.tenant_id AND fo.file_id=lr.document_file_id
                 WHERE lr.tenant_id=? AND lr.institution_id=? AND lr.status='APPROVED'
                   AND lr.start_date<=? AND lr.end_date>=?
                   AND (?::uuid IS NULL OR sa.department_id=?)
                   AND (NOT ? OR EXISTS (
                       SELECT 1
                         FROM app.class_teacher_assignment cta
                         JOIN app.staff_assignment teacher ON teacher.tenant_id=cta.tenant_id
                          AND teacher.staff_assignment_id=cta.staff_assignment_id
                         WHERE cta.tenant_id=lr.tenant_id AND cta.institution_id=lr.institution_id
                           AND teacher.staff_profile_id=lr.for_staff_profile_id
                           AND cta.effective_from<=lr.end_date
                           AND (cta.effective_to IS NULL OR cta.effective_to>=lr.start_date)
                   ))
                 ORDER BY lr.start_date,sp.full_name
                """, (rs, row) -> new StaffAwayResponse(
                    rs.getObject("staff_profile_id", UUID.class),
                    rs.getString("full_name"), rs.getString("designation"),
                    rs.getDate("start_date").toLocalDate(), rs.getDate("end_date").toLocalDate(),
                    rs.getObject("document_file_id", UUID.class), rs.getString("scan_status")),
                tenantId, institutionId, Date.valueOf(through), Date.valueOf(from),
                departmentId, departmentId, classTeachersOnly));
    }

    private TenantPrincipal tenantPrincipal(UUID tenantId, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException(
                    "Your institution session could not be verified. Sign in again or contact your Admin or EDU 360 support.");
        }
        return principal;
    }

    public record StaffAwayResponse(UUID staffProfileId, String staffName, String designation, LocalDate startDate, LocalDate endDate, UUID documentFileId, String documentScanStatus) {}
}
