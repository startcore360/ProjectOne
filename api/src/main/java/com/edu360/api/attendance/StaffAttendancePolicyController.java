package com.edu360.api.attendance;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;

import lombok.RequiredArgsConstructor;

/** Attendance policy endpoints reuse the existing institution attendance configuration action. */
@RestController
@RequiredArgsConstructor
public class StaffAttendancePolicyController {
    private final StaffAttendancePolicyService service;
    private final PermissionEvaluatorService permissions;

    @GetMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/attendance-policy",
            "/api/tenants/{tenantId}/institutions/{institutionId}/attendance-policy"})
    public ResponseEntity<StaffAttendancePolicyService.Policy> get(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        var actor = new RbacPrincipal(tenantId, principal.userAccountId());
        permissions.authorize(actor, "STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE",
                permissions.targetScope(actor, institutionId, null), RbacTarget.NONE);
        return ResponseEntity.ok(service.getCurrent(tenantId, institutionId, principal.userAccountId()));
    }

    @PutMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/attendance-policy",
            "/api/tenants/{tenantId}/institutions/{institutionId}/attendance-policy"})
    public ResponseEntity<StaffAttendancePolicyService.Policy> save(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, @RequestBody StaffAttendancePolicyService.PolicyRequest request,
            Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        var actor = new RbacPrincipal(tenantId, principal.userAccountId());
        permissions.authorize(actor, "STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE",
                permissions.targetScope(actor, institutionId, null), RbacTarget.NONE);
        return ResponseEntity.ok(service.save(tenantId, institutionId, principal.userAccountId(), request));
    }

    @GetMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/attendance-location",
            "/api/tenants/{tenantId}/institutions/{institutionId}/attendance-location"})
    public ResponseEntity<StaffAttendancePolicyService.LocationSettings> getLocation(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        var actor = new RbacPrincipal(tenantId, principal.userAccountId());
        permissions.authorize(actor, "STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE",
                permissions.targetScope(actor, institutionId, null), RbacTarget.NONE);
        return ResponseEntity.ok(service.getLocation(tenantId, institutionId));
    }

    @PutMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/attendance-location",
            "/api/tenants/{tenantId}/institutions/{institutionId}/attendance-location"})
    public ResponseEntity<StaffAttendancePolicyService.LocationSettings> saveLocation(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId,
            @RequestBody StaffAttendancePolicyService.LocationSettingsRequest request,
            Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        var actor = new RbacPrincipal(tenantId, principal.userAccountId());
        permissions.authorize(actor, "STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE",
                permissions.targetScope(actor, institutionId, null), RbacTarget.NONE);
        return ResponseEntity.ok(service.saveLocation(tenantId, institutionId, principal.userAccountId(), request));
    }

    private TenantPrincipal principal(Authentication authentication, UUID tenantId) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal p)
                || !tenantId.equals(p.tenantId())) throw new AccessDeniedException("Tenant authentication required.");
        return p;
    }
}
