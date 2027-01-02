package com.edu360.api.rbac;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserAccount;
import com.edu360.api.identity.UserAccountId;
import com.edu360.api.identity.UserAccountRepository;
import com.edu360.api.identity.UserType;

import lombok.extern.slf4j.Slf4j;

/**
 * Enforces T01 (institution scope boundary) and T02 (governance hierarchy boundary)
 * checks on target user accounts before administrative mutations.
 *
 * It also protects the reserved SYSTEM account: the one per-tenant job actor that
 * TenantSystemActorProvisioner creates ("EDU 360 System", ACTIVE, no login). About ten scheduled jobs
 * look it up by user_type='SYSTEM' AND status='ACTIVE', so no tenant admin may view, edit, deactivate,
 * reset, unlock or re-role it. {@link #assertNotSystemAccount} is the one shared check (403).
 */
@Component
@Slf4j
public class UserGovernanceGuard {

    /** 403 message for any tenant-admin action aimed at the reserved SYSTEM account. */
    public static final String SYSTEM_ACCOUNT_MESSAGE =
            "This is a reserved system account and cannot be changed.";

    public static final Set<String> TOP_GOVERNANCE_ROLES = Set.of(
            "UNIVERSITY_ADMIN",
            "VICE_CHANCELLOR",
            "REGISTRAR",
            "MANAGEMENT",
            "PRINCIPAL_COLLEGE",
            "SCHOOL_PRINCIPAL"
    );

    /**
     * TPA-06: the Admin owner of a standalone school or college hires the Principal and must be able to
     * reset or deactivate that account. Only the owner counts, meaning the Admin holding the TENANT-scope
     * assignment that tenant creation gives them (RoleAssignmentService refuses to hand that out any other
     * way). An ordinary Admin assigned to one institution stays below the Principal (A-06, REG-A06-2).
     */
    private static final Set<String> OWNER_ADMIN_ROLES = Set.of("SCHOOL_ADMIN", "COLLEGE_ADMIN");

    private static boolean isTopGovernance(RoleDefinition def, UserRoleAssignment assignment) {
        if (def == null) {
            return false;
        }
        return TOP_GOVERNANCE_ROLES.contains(def.getRoleCode())
                || (OWNER_ADMIN_ROLES.contains(def.getRoleCode()) && assignment.getScopeType() == ScopeType.TENANT);
    }

    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    private final RoleDefinitionRepository roleDefinitionRepository;
    /** Null only in unit tests that build the guard without it; the SYSTEM check is then skipped here
     *  (callers that load the account also run the static check). */
    private final UserAccountRepository userAccountRepository;

    public UserGovernanceGuard(UserRoleAssignmentRepository userRoleAssignmentRepository,
                               RoleDefinitionRepository roleDefinitionRepository) {
        this(userRoleAssignmentRepository, roleDefinitionRepository, null);
    }

    @Autowired
    public UserGovernanceGuard(UserRoleAssignmentRepository userRoleAssignmentRepository,
                               RoleDefinitionRepository roleDefinitionRepository,
                               UserAccountRepository userAccountRepository) {
        this.userRoleAssignmentRepository = userRoleAssignmentRepository;
        this.roleDefinitionRepository = roleDefinitionRepository;
        this.userAccountRepository = userAccountRepository;
    }

    /** 403 when the account is the reserved SYSTEM job actor. A null account is left to the caller (404). */
    public static void assertNotSystemAccount(UserAccount account) {
        if (account != null && account.getUserType() == UserType.SYSTEM) {
            throw new UnauthorizedException(SYSTEM_ACCOUNT_MESSAGE);
        }
    }

    /** 403 when the target user is the reserved SYSTEM job actor. A missing user is left to the caller (404). */
    public void assertNotSystemAccount(UUID tenantId, UUID targetUserAccountId) {
        if (userAccountRepository == null || tenantId == null || targetUserAccountId == null) {
            return;
        }
        userAccountRepository.findById(new UserAccountId(tenantId, targetUserAccountId))
                .ifPresent(account -> {
                    if (account.getUserType() == UserType.SYSTEM) {
                        log.warn("Blocked tenant-admin action on reserved SYSTEM account {} in tenant {}",
                                targetUserAccountId, tenantId);
                    }
                    assertNotSystemAccount(account);
                });
    }

    /**
     * Verifies that the caller has authority over the target user:
     * 1. If institutionId is scoped, the target user must belong to that institution (T01).
     * 2. Lower-tier admins cannot reset or deactivate top governance leaders (T02).
     * 0. Before both: the target must not be the reserved SYSTEM account (403).
     */
    public void checkTargetUserAuthority(UUID tenantId, UUID callerUserAccountId, UUID targetUserAccountId, UUID institutionId) {
        Objects.requireNonNull(tenantId, "tenantId is required");
        Objects.requireNonNull(callerUserAccountId, "callerUserAccountId is required");
        Objects.requireNonNull(targetUserAccountId, "targetUserAccountId is required");

        // The reserved SYSTEM job actor is never an admin target (it cannot sign in, so it is never the caller).
        assertNotSystemAccount(tenantId, targetUserAccountId);

        if (callerUserAccountId.equals(targetUserAccountId)) {
            return; // Self-checks (e.g. self-deactivation) handled by calling controller
        }

        List<UserRoleAssignment> targetAssignments = userRoleAssignmentRepository
                .findByIdTenantIdAndUserAccountIdAndStatus(tenantId, targetUserAccountId, AssignmentStatus.ACTIVE);

        // T01: Institution scope boundary
        if (institutionId != null && !targetAssignments.isEmpty()) {
            boolean inInstitution = targetAssignments.stream()
                    .anyMatch(a -> institutionId.equals(a.getInstitutionId()));
            if (!inInstitution) {
                log.warn("T01 violation: caller {} attempted to manage target {} outside scoped institution {}",
                        callerUserAccountId, targetUserAccountId, institutionId);
                throw new UnauthorizedException("Target user does not belong to the requested institution scope.");
            }
        }

        checkHierarchy(tenantId, callerUserAccountId, targetUserAccountId, targetAssignments);
    }

    /**
     * QA S8: the TENANT-scoped form of a password reset / unlock / temporary-password reveal, for the
     * tenant-wide governance accounts (Management, Governing body approver, Vice Chancellor, Data
     * protection contact) that belong to no institution. T01 has nothing to compare against for them,
     * so instead of T01 the target must hold at least one ACTIVE assignment and every one of them must
     * be TENANT-scope; a target with any institution or department assignment is refused here and must
     * be handled through the institution-scoped form (which still runs T01). T02 runs unchanged, the
     * SYSTEM account is refused, and so is the caller's own account (they change their own password
     * from their profile, never through an admin reset).
     */
    public void checkTenantScopedTargetAuthority(UUID tenantId, UUID callerUserAccountId, UUID targetUserAccountId) {
        Objects.requireNonNull(tenantId, "tenantId is required");
        Objects.requireNonNull(callerUserAccountId, "callerUserAccountId is required");
        Objects.requireNonNull(targetUserAccountId, "targetUserAccountId is required");

        assertNotSystemAccount(tenantId, targetUserAccountId);

        if (callerUserAccountId.equals(targetUserAccountId)) {
            throw new UnauthorizedException("You cannot reset your own account here. Change your password from your profile.");
        }

        List<UserRoleAssignment> targetAssignments = userRoleAssignmentRepository
                .findByIdTenantIdAndUserAccountIdAndStatus(tenantId, targetUserAccountId, AssignmentStatus.ACTIVE);
        boolean tenantWideOnly = targetAssignments != null && !targetAssignments.isEmpty()
                && targetAssignments.stream().allMatch(a -> a.getScopeType() == ScopeType.TENANT);
        if (!tenantWideOnly) {
            log.warn("Tenant-scope reset refused: caller {} targeted {} which is not a tenant-wide-only account",
                    callerUserAccountId, targetUserAccountId);
            throw new UnauthorizedException(
                    "This account belongs to an institution. Manage it from that institution's user list.");
        }

        checkHierarchy(tenantId, callerUserAccountId, targetUserAccountId, targetAssignments);
    }

    /**
     * TPA-24: a tenant-wide governance member may be deactivated only by the top post of the tenant, which is the
     * owner Admin (TPA-06: School Admin or College Admin at TENANT scope; TPA-05: University Admin). Other roles
     * that hold USER_DEACTIVATE, such as IT, keep it for their own institution only.
     */
    public void requireOwnerAdmin(UUID tenantId, UUID callerUserAccountId) {
        boolean owner = userRoleAssignmentRepository
                .findByIdTenantIdAndUserAccountIdAndStatus(tenantId, callerUserAccountId, AssignmentStatus.ACTIVE).stream()
                .filter(a -> a.getScopeType() == ScopeType.TENANT)
                .map(a -> roleDefinitionRepository.findById(new RoleDefinitionId(tenantId, a.getRoleDefinitionId())).orElse(null))
                .anyMatch(def -> def != null && (OWNER_ADMIN_ROLES.contains(def.getRoleCode())
                        || "UNIVERSITY_ADMIN".equals(def.getRoleCode())));
        if (!owner) {
            throw new UnauthorizedException("Only the owner Admin can deactivate a governance member.");
        }
    }

    /** T02: a caller who is not top governance may not manage a top-governance target. */
    private void checkHierarchy(UUID tenantId, UUID callerUserAccountId, UUID targetUserAccountId,
                                List<UserRoleAssignment> targetAssignments) {
        // T02: Hierarchy protection
        if (!targetAssignments.isEmpty()) {
            boolean targetIsTopGovernance = targetAssignments.stream().anyMatch(a -> {
                RoleDefinition def = roleDefinitionRepository
                        .findById(new RoleDefinitionId(tenantId, a.getRoleDefinitionId()))
                        .orElse(null);
                return isTopGovernance(def, a);
            });

            if (targetIsTopGovernance) {
                List<UserRoleAssignment> callerAssignments = userRoleAssignmentRepository
                        .findByIdTenantIdAndUserAccountIdAndStatus(tenantId, callerUserAccountId, AssignmentStatus.ACTIVE);

                boolean callerIsTopGovernance = callerAssignments.stream().anyMatch(a -> {
                    RoleDefinition def = roleDefinitionRepository
                            .findById(new RoleDefinitionId(tenantId, a.getRoleDefinitionId()))
                            .orElse(null);
                    return isTopGovernance(def, a);
                });

                if (!callerIsTopGovernance) {
                    log.warn("T02 violation: lower admin {} attempted to modify top governance account {}",
                            callerUserAccountId, targetUserAccountId);
                    throw new UnauthorizedException("Insufficient governance authority to modify this account.");
                }
            }
        }
    }
}
