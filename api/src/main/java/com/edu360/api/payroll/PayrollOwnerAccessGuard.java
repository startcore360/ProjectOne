package com.edu360.api.payroll;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.TenantHandoverService;

/**
 * TPA-07 owner access without changing the shared permission evaluator. When the owner has
 * handed payroll over, the existing handover service reports that state and its existing
 * reason-backed Step in endpoint restores the owner's access for the short step-in window.
 */
@Component
public class PayrollOwnerAccessGuard {
    private final PermissionEvaluatorService permissions;
    private final TenantHandoverService handovers;

    public PayrollOwnerAccessGuard(PermissionEvaluatorService permissions, TenantHandoverService handovers) {
        this.permissions = permissions;
        this.handovers = handovers;
    }

    public void authorize(RbacPrincipal caller, UUID institutionId, String ownerAction,
            String nonOwnerAction, RbacTarget target) {
        if (permissions.isOwnerPost(caller)) {
            requirePayrollNotHandedOver(caller);
            permissions.authorize(caller, ownerAction, RbacScope.institution(institutionId),
                    target == null ? RbacTarget.NONE : target);
        } else {
            permissions.authorize(caller, nonOwnerAction, RbacScope.institution(institutionId),
                    target == null ? RbacTarget.NONE : target);
        }
    }

    public void requirePayrollNotHandedOver(RbacPrincipal caller) {
        if (!permissions.isOwnerPost(caller)) return;
        boolean stepInRequired = handovers.list(caller).stream()
                .filter(group -> "payroll".equalsIgnoreCase(group.group()))
                .anyMatch(TenantHandoverService.GroupState::ownerMustStepIn);
        if (stepInRequired) {
            throw new UnauthorizedException(
                    "Payroll work has been handed to another role. Ask that person to continue, or use Step in with a reason to work on payroll for a short time.");
        }
    }

    public void authorizeSalaryView(RbacPrincipal caller, UUID institutionId, UUID staffProfileId) {
        authorize(caller, institutionId, "STAFF_RECORD_VIEW", "SALARY_INDIVIDUAL_VIEW",
                RbacTarget.of(staffProfileId));
    }
}
