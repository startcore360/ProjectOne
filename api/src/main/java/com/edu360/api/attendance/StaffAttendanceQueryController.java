package com.edu360.api.attendance;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;

import lombok.RequiredArgsConstructor;

/** Institution register, monthly report and substitute-read endpoints. */
@RestController
@RequiredArgsConstructor
public class StaffAttendanceQueryController {
    private final StaffAttendanceQueryService service;
    private final PermissionEvaluatorService permissions;

    @GetMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/staff-attendance/dashboard",
            "/api/tenants/{tenantId}/institutions/{institutionId}/staff-attendance/dashboard"})
    public ResponseEntity<PrincipalAttendanceDashboardReadPort.DashboardCounts> dashboard(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @RequestParam LocalDate date, Authentication authentication) {
        authorize(authentication,tenantId,institutionId);
        return ResponseEntity.ok(service.dashboardCounts(tenantId,institutionId,date));
    }

    @GetMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/staff-attendance/register",
            "/api/tenants/{tenantId}/institutions/{institutionId}/staff-attendance/register"})
    public ResponseEntity<StaffAttendanceQueryService.Register> register(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, @RequestParam LocalDate date, Authentication authentication) {
        TenantPrincipal principal = authorize(authentication, tenantId, institutionId);
        return ResponseEntity.ok(service.register(tenantId,institutionId,date));
    }

    @GetMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/staff-attendance/report",
            "/api/tenants/{tenantId}/institutions/{institutionId}/staff-attendance/report"})
    public ResponseEntity<List<StaffAttendanceQueryService.MonthlyRow>> report(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, @RequestParam YearMonth month, Authentication authentication) {
        authorize(authentication, tenantId, institutionId);
        return ResponseEntity.ok(service.report(tenantId,institutionId,month));
    }

    @GetMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/staff-attendance/report.csv",
            "/api/tenants/{tenantId}/institutions/{institutionId}/staff-attendance/report.csv"})
    public ResponseEntity<byte[]> reportCsv(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, @RequestParam YearMonth month, Authentication authentication) {
        authorize(authentication, tenantId, institutionId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=staff-attendance-" + month + ".csv")
                .body(service.csv(tenantId,institutionId,month));
    }

    @GetMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/staff-attendance/substitute-needs",
            "/api/tenants/{tenantId}/institutions/{institutionId}/staff-attendance/substitute-needs"})
    public ResponseEntity<List<SubstitutePlanningAttendanceReadPort.StaffAway>> substituteNeeds(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @RequestParam LocalDate date, Authentication authentication) {
        authorize(authentication, tenantId, institutionId);
        return ResponseEntity.ok(service.substituteNeeds(tenantId,institutionId,date));
    }

    private TenantPrincipal authorize(Authentication authentication, UUID tenantId, UUID institutionId) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal p)
                || !tenantId.equals(p.tenantId())) throw new AccessDeniedException("Tenant authentication required.");
        RbacPrincipal actor = new RbacPrincipal(tenantId,p.userAccountId());
        permissions.authorize(actor,"STAFF_ATTENDANCE_CHECKIN_REVIEW",
                permissions.targetScope(actor,institutionId,null),RbacTarget.NONE);
        return p;
    }
}
