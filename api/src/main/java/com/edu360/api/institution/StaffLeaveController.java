package com.edu360.api.institution;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserType;
import com.edu360.api.selfservice.StaffLeaveCancelService;
import com.edu360.api.selfservice.StaffLeaveService;
import com.edu360.api.selfservice.UnpaidLeaveService;
import com.edu360.api.selfservice.dto.LeaveBalanceCreditRequest;
import com.edu360.api.selfservice.dto.StaffLeaveBalanceResponse;
import com.edu360.api.selfservice.dto.StaffLeaveTypeResponse;
import com.edu360.api.selfservice.dto.StaffLeaveTypeSetRequest;
import com.edu360.api.selfservice.dto.StaffLeaveTypeRenameRequest;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StaffLeaveController {
    private final StaffLeaveService staffLeaveService;
    private final UnpaidLeaveService unpaidLeaveService;
    private final StaffLeaveCancelService cancelService;

    /** Why the leave is cancelled, 5 to 500 characters. */
    public record CancelLeaveRequest(String reason) {}

    @GetMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/leave-types",
                 "/api/tenants/{tenantId}/institutions/{institutionId}/leave-types"})
    public ResponseEntity<List<StaffLeaveTypeResponse>> getInstitutionLeaveTypes(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId, Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        return ResponseEntity.ok(staffLeaveService.institutionLeaveTypes(
                tenantId, principal.userAccountId(), institutionId));
    }

    @PostMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/leave-types",
                  "/api/tenants/{tenantId}/institutions/{institutionId}/leave-types"})
    public ResponseEntity<StaffLeaveTypeResponse> createInstitutionLeaveType(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @RequestBody StaffLeaveTypeSetRequest request, Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        return ResponseEntity.status(201).body(staffLeaveService.createLeaveType(
                tenantId, principal.userAccountId(), institutionId, request));
    }

    @PutMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/leave-types/{leaveTypeId}",
                 "/api/tenants/{tenantId}/institutions/{institutionId}/leave-types/{leaveTypeId}"})
    public ResponseEntity<StaffLeaveTypeResponse> renameInstitutionLeaveType(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId, @PathVariable UUID leaveTypeId,
            @RequestBody StaffLeaveTypeRenameRequest request, Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        return ResponseEntity.ok(staffLeaveService.renameLeaveType(
                tenantId, principal.userAccountId(), institutionId, leaveTypeId,
                request == null ? null : request.leaveName()));
    }

    @PatchMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/leave-types/{leaveTypeId}/deactivation",
                   "/api/tenants/{tenantId}/institutions/{institutionId}/leave-types/{leaveTypeId}/deactivation"})
    public ResponseEntity<StaffLeaveTypeResponse> deactivateInstitutionLeaveType(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId, @PathVariable UUID leaveTypeId,
            Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        return ResponseEntity.ok(staffLeaveService.deactivateLeaveType(
                tenantId, principal.userAccountId(), institutionId, leaveTypeId));
    }

    @GetMapping({"/v1/tenants/{tenantId}/staff/{staffProfileId}/leave-balances",
                 "/api/tenants/{tenantId}/staff/{staffProfileId}/leave-balances"})
    public ResponseEntity<List<StaffLeaveBalanceResponse>> getBalances(
            @PathVariable UUID tenantId, @PathVariable UUID staffProfileId, Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        return ResponseEntity.ok(staffLeaveService.balancesForActor(tenantId, principal.userAccountId(), staffProfileId));
    }

    @PostMapping({"/v1/tenants/{tenantId}/staff/{staffProfileId}/leave-balances",
                  "/api/tenants/{tenantId}/staff/{staffProfileId}/leave-balances"})
    public ResponseEntity<StaffLeaveBalanceResponse> creditBalance(
            @PathVariable UUID tenantId, @PathVariable UUID staffProfileId,
            @RequestBody LeaveBalanceCreditRequest request, Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        return ResponseEntity.status(201).body(
                staffLeaveService.creditBalance(tenantId, principal.userAccountId(), staffProfileId, request));
    }

    @GetMapping({"/v1/tenants/{tenantId}/staff-leave/unpaid-to-confirm", "/api/tenants/{tenantId}/staff-leave/unpaid-to-confirm"})
    public ResponseEntity<List<UnpaidLeaveService.UnpaidLeave>> unpaidToConfirm(@PathVariable UUID tenantId,
            @RequestParam(required = false) UUID institutionId, Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        return ResponseEntity.ok(unpaidLeaveService.waiting(tenantId, principal.userAccountId(), institutionId));
    }

    @GetMapping({"/v1/tenants/{tenantId}/staff-leave/approved-by-me", "/api/tenants/{tenantId}/staff-leave/approved-by-me"})
    public ResponseEntity<List<StaffLeaveCancelService.CancellableLeave>> approvedByMe(
            @PathVariable UUID tenantId, Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        return ResponseEntity.ok(cancelService.cancellableByFinalApprover(tenantId, principal.userAccountId()));
    }

    @PostMapping({"/v1/tenants/{tenantId}/staff-leave/requests/{leaveRequestId}/confirm-loss-of-pay",
                  "/api/tenants/{tenantId}/staff-leave/requests/{leaveRequestId}/confirm-loss-of-pay"})
    public ResponseEntity<Void> confirmLossOfPay(
            @PathVariable UUID tenantId, @PathVariable UUID leaveRequestId, Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        unpaidLeaveService.confirm(tenantId, principal.userAccountId(), leaveRequestId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping({"/v1/tenants/{tenantId}/staff-leave/requests/{leaveRequestId}/cancel-final",
                  "/api/tenants/{tenantId}/staff-leave/requests/{leaveRequestId}/cancel-final"})
    public ResponseEntity<StaffLeaveCancelService.CancelResult> cancelByFinalApprover(
            @PathVariable UUID tenantId, @PathVariable UUID leaveRequestId,
            @RequestBody(required = false) CancelLeaveRequest body, Authentication authentication) {
        TenantPrincipal principal = principal(authentication, tenantId);
        return ResponseEntity.ok(cancelService.cancelByFinalApprover(tenantId, principal.userAccountId(), leaveRequestId,
                body == null ? null : body.reason()));
    }

    private static TenantPrincipal principal(Authentication authentication, UUID tenantId) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal p)) {
            throw new AccessDeniedException("Authentication required");
        }
        if (!tenantId.equals(p.tenantId())) throw new AccessDeniedException("Cross-tenant access forbidden");
        if (p.userType() != UserType.STAFF) throw new AccessDeniedException("Staff access required");
        return p;
    }
}
