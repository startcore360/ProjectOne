package com.edu360.api.attendance;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;

import lombok.RequiredArgsConstructor;

/** Staff correction requests; all decisions remain in the shared approval inbox. */
@RestController
@RequiredArgsConstructor
public class StaffAttendanceCorrectionController {
    private final StaffAttendanceCorrectionService service;

    @PostMapping({"/v1/tenants/{tenantId}/me/attendance-corrections",
            "/api/tenants/{tenantId}/me/attendance-corrections"})
    public ResponseEntity<StaffAttendanceCorrectionService.CorrectionCreated> request(
            @PathVariable UUID tenantId,
            @RequestBody StaffAttendanceCorrectionService.CorrectionRequest request,
            Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        return ResponseEntity.status(201).body(service.request(tenantId, principal, request));
    }

    @GetMapping({"/v1/tenants/{tenantId}/me/attendance-corrections",
            "/api/tenants/{tenantId}/me/attendance-corrections"})
    public ResponseEntity<List<StaffAttendanceCorrectionService.CorrectionSummary>> ownRequests(
            @PathVariable UUID tenantId, Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        return ResponseEntity.ok(service.ownRequests(tenantId, principal.userAccountId()));
    }

    private TenantPrincipal principal(Authentication authentication, UUID tenantId) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal p)
                || !tenantId.equals(p.tenantId())) throw new AccessDeniedException("Tenant authentication required.");
        return p;
    }
}
