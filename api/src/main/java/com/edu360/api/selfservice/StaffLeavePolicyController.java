package com.edu360.api.selfservice;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.selfservice.dto.LeaveCarryForwardPreviewResponse;
import com.edu360.api.selfservice.dto.StaffLeavePolicyRequest;
import com.edu360.api.selfservice.dto.StaffLeavePolicyResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({
        "/v1/tenants/{tenantId}/institutions/{institutionId}/staff-leave-policies",
        "/api/tenants/{tenantId}/institutions/{institutionId}/staff-leave-policies"
})
public class StaffLeavePolicyController {
    private final StaffLeavePolicyService policies;

    public StaffLeavePolicyController(StaffLeavePolicyService policies) {
        this.policies = policies;
    }

    @GetMapping
    public ResponseEntity<List<StaffLeavePolicyResponse>> list(
            @PathVariable UUID tenantId,
            @PathVariable UUID institutionId,
            Authentication authentication) {
        TenantPrincipal principal = tenantPrincipal(tenantId, authentication);
        return ResponseEntity.ok(policies.listPolicies(tenantId, principal.userAccountId(), institutionId));
    }

    @PutMapping
    public ResponseEntity<StaffLeavePolicyResponse> save(
            @PathVariable UUID tenantId,
            @PathVariable UUID institutionId,
            @RequestBody StaffLeavePolicyRequest request,
            Authentication authentication) {
        TenantPrincipal principal = tenantPrincipal(tenantId, authentication);
        return ResponseEntity.ok(policies.savePolicy(tenantId, principal.userAccountId(), institutionId, request));
    }

    @PostMapping("/carry-forward-preview")
    public ResponseEntity<LeaveCarryForwardPreviewResponse> previewCarryForward(
            @PathVariable UUID tenantId,
            @PathVariable UUID institutionId,
            @RequestParam int leaveYear,
            Authentication authentication) {
        TenantPrincipal principal = tenantPrincipal(tenantId, authentication);
        return ResponseEntity.ok(policies.previewCarryForward(
                tenantId, principal.userAccountId(), institutionId, leaveYear));
    }

    @PostMapping("/carry-forward")
    public ResponseEntity<LeaveCarryForwardPreviewResponse> applyCarryForward(
            @PathVariable UUID tenantId,
            @PathVariable UUID institutionId,
            @RequestParam int leaveYear,
            Authentication authentication) {
        TenantPrincipal principal = tenantPrincipal(tenantId, authentication);
        return ResponseEntity.ok(policies.applyCarryForward(
                tenantId, principal.userAccountId(), institutionId, leaveYear));
    }

    private TenantPrincipal tenantPrincipal(UUID tenantId, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException(
                    "Your institution session could not be verified. Sign in again or contact your Admin or EDU 360 support.");
        }
        return principal;
    }
}
