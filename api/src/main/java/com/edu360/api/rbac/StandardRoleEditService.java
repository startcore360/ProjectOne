package com.edu360.api.rbac;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.dto.StandardRoleResponse;
import com.edu360.api.tenant.TenantRepository;

import lombok.RequiredArgsConstructor;

/**
 * WHAT: lets the owner of a STANDALONE school or college change what a standard role may do in
 * their own institution, and put it back (TPA-03 "Editable templates", OD-62).
 *
 * HOW: only app.role_action rows of this tenant change; ref.standard_role_action (the platform's
 * list) is never touched and is what "reset to default" restores. A save changes only the
 * difference: permissions the owner did not tick or untick keep their rows untouched.
 *
 * WHY the limits: TPA-04 / D3 CR-01, CR-03, CR-04, CR-10 stay in force. Locked actions and
 * approval actions can't be added or removed, nobody gives or takes a permission they don't hold,
 * and nobody changes a role they hold themselves. University tenants are not covered (PO,
 * 3 Dec 2026: standalone only for now).
 */
@Service
@RequiredArgsConstructor
public class StandardRoleEditService {

    private static final Set<String> STANDALONE_TYPES = Set.of("STANDALONE_SCHOOL", "STANDALONE_COLLEGE");
    private static final Set<String> OWNER_ROLES = Set.of("SCHOOL_ADMIN", "COLLEGE_ADMIN");

    private final RoleDefinitionRepository roleDefinitionRepository;
    private final RoleActionRepository roleActionRepository;
    private final ActionCatalogRepository actionCatalogRepository;
    private final StandardRoleRepository standardRoleRepository;
    private final StandardRoleActionRepository standardRoleActionRepository;
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    private final TenantRepository tenantRepository;
    private final PermissionEvaluatorService permissionEvaluatorService;
    private final RoleAssignmentService roleAssignmentService;
    private final AuditLogService auditLogService;

    /** What the role may do now, what it does by default, and what this caller may change. */
    @Transactional(readOnly = true)
    public StandardRoleResponse get(RbacPrincipal principal, String roleCode) {
        Caller caller = authorize(principal);
        StandardRole standard = standard(roleCode);
        return response(principal, caller, standard);
    }

    @Transactional
    public StandardRoleResponse update(RbacPrincipal principal, String roleCode, List<String> actionCodes) {
        Caller caller = authorize(principal);
        StandardRole standard = standard(roleCode);
        requireEditable(principal, caller, standard);

        RoleDefinition role = definition(principal, standard);
        Set<String> wanted = actionCodes.stream().map(code -> code.trim().toUpperCase())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<String> current = currentActions(principal.tenantId(), role);
        List<String> added = wanted.stream().filter(code -> !current.contains(code)).toList();
        List<String> removed = current.stream().filter(code -> !wanted.contains(code)).toList();
        if (added.isEmpty() && removed.isEmpty()) {
            return response(principal, caller, standard);
        }
        boolean sensitive = false;
        for (String code : Stream.concat(added.stream(), removed.stream()).toList()) {
            ActionCatalog action = requireChangeable(principal, caller, code);
            sensitive |= added.contains(code) && action.getSensitiveClass() != null;
        }

        apply(principal, role, added, removed);
        if (sensitive) {
            role.setSensitiveRole(true);
        }
        role.setUpdatedBy(principal.userAccountId());
        roleDefinitionRepository.save(role);
        record(principal, role, "permissions changed. Added: " + added + ". Removed: " + removed + ".");
        return response(principal, caller, standard);
    }

    /** Puts the role back to the platform's standard list. */
    @Transactional
    public StandardRoleResponse reset(RbacPrincipal principal, String roleCode) {
        Caller caller = authorize(principal);
        StandardRole standard = standard(roleCode);
        requireEditable(principal, caller, standard);

        RoleDefinition role = definition(principal, standard);
        Set<String> current = currentActions(principal.tenantId(), role);
        Set<String> defaults = defaultActions(standard.getRoleCode());
        List<String> added = defaults.stream().filter(code -> !current.contains(code)).toList();
        List<String> removed = current.stream().filter(code -> !defaults.contains(code)).toList();
        if (!added.isEmpty() || !removed.isEmpty()) {
            apply(principal, role, added, removed);
            role.setUpdatedBy(principal.userAccountId());
            roleDefinitionRepository.save(role);
            record(principal, role, "reset to default. Added: " + added + ". Removed: " + removed + ".");
        }
        return response(principal, caller, standard);
    }

    // ------------------------------------------------------------------------------------------

    private record Caller(RbacScope scope, UserRoleAssignment assignment, boolean standaloneOwner) {
    }

    private Caller authorize(RbacPrincipal principal) {
        Objects.requireNonNull(principal, "principal is required");
        UserRoleAssignment active = permissionEvaluatorService.activeAssignment(principal).orElse(null);
        RbacScope scope = active != null ? PermissionEvaluatorService.scopeOf(active) : RbacScope.tenant();
        permissionEvaluatorService.authorize(principal, "ROLE_CUSTOM_MANAGE", scope, RbacTarget.NONE);

        boolean owner = active != null && active.getScopeType() == ScopeType.TENANT
                && roleDefinitionRepository
                        .findById(new RoleDefinitionId(principal.tenantId(), active.getRoleDefinitionId()))
                        .map(r -> OWNER_ROLES.contains(r.getRoleCode()))
                        .orElse(false)
                && tenantRepository.findById(principal.tenantId())
                        .map(t -> STANDALONE_TYPES.contains(t.getTenantType()))
                        .orElse(false);
        return new Caller(scope, active, owner);
    }

    private StandardRole standard(String roleCode) {
        return standardRoleRepository.findById(roleCode)
                .filter(role -> role.getRoleLevel() != RoleLevel.PLATFORM)
                .orElseThrow(() -> new ResourceNotFoundException("Role " + roleCode + " was not found."));
    }

    /** Null when the change is allowed, otherwise the plain reason shown to the user. */
    private String refusal(RbacPrincipal principal, Caller caller, StandardRole standard) {
        if (!caller.standaloneOwner()) {
            return "Only the admin of a standalone school or college can change standard roles.";
        }
        RoleDefinition copy = existing(principal.tenantId(), standard.getRoleCode());
        boolean holdsIt = copy != null && permissionEvaluatorService.heldAssignments(principal).stream()
                .anyMatch(a -> copy.getId().getRoleDefinitionId().equals(a.getRoleDefinitionId()));
        if (holdsIt || OWNER_ROLES.contains(standard.getRoleCode())) {
            return "You can't change your own role, so nobody can lock themselves out or give themselves more.";
        }
        return null;
    }

    private void requireEditable(RbacPrincipal principal, Caller caller, StandardRole standard) {
        String refusal = refusal(principal, caller, standard);
        if (refusal != null) {
            throw new UnauthorizedException(refusal);
        }
    }

    private ActionCatalog requireChangeable(RbacPrincipal principal, Caller caller, String code) {
        ActionCatalog action = actionCatalogRepository.findById(code).orElse(null);
        if (action == null || PermissionEvaluatorService.isLockedForCustomRoles(code)) {
            throw new BusinessRuleViolationException("LOCKED_ACTION_FORBIDDEN",
                    "Permission " + code + " is locked and cannot be added to or removed from a role (CR-03).");
        }
        if (action.isApprovalAction()) {
            throw new BusinessRuleViolationException("APPROVAL_ACTION_FORBIDDEN",
                    "Permission " + code + " is an approval step. Approval power comes only from approval chains (CR-10).");
        }
        PermissionDecision decision = permissionEvaluatorService.can(principal, code, caller.scope(), RbacTarget.NONE);
        if (decision == null || !decision.allowed()) {
            throw new BusinessRuleViolationException("ACTION_NOT_HELD",
                    "You do not hold permission " + code + ", so you cannot change it (CR-04).");
        }
        return action;
    }

    private RoleDefinition existing(UUID tenantId, String roleCode) {
        return roleDefinitionRepository.findByIdTenantIdAndRoleCode(tenantId, roleCode)
                .filter(role -> role.getRoleOrigin() == RoleOrigin.STANDARD)
                .orElse(null);
    }

    /** The tenant's own copy of the role, made now if nobody has been given it yet. */
    private RoleDefinition definition(RbacPrincipal principal, StandardRole standard) {
        RoleDefinition copy = existing(principal.tenantId(), standard.getRoleCode());
        return copy != null ? copy : roleAssignmentService.createRoleDefinitionFromStandard(
                principal.tenantId(), principal.userAccountId(), standard.getRoleCode());
    }

    private Set<String> currentActions(UUID tenantId, RoleDefinition role) {
        return roleActionRepository
                .findByIdTenantIdAndRoleDefinitionId(tenantId, role.getId().getRoleDefinitionId())
                .stream().map(RoleAction::getActionCode)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private Set<String> defaultActions(String roleCode) {
        return standardRoleActionRepository.findByRoleCode(roleCode).stream()
                .map(StandardRoleAction::getActionCode)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private void apply(RbacPrincipal principal, RoleDefinition role, List<String> added, List<String> removed) {
        UUID tenantId = principal.tenantId();
        UUID roleDefinitionId = role.getId().getRoleDefinitionId();
        if (!removed.isEmpty()) {
            roleActionRepository.deleteByIdTenantIdAndRoleDefinitionIdAndActionCodeIn(tenantId, roleDefinitionId, removed);
        }
        for (String code : added) {
            roleActionRepository.save(RoleAction.builder()
                    .id(new RoleActionId(tenantId, UUID.randomUUID()))
                    .roleDefinitionId(roleDefinitionId)
                    .actionCode(code)
                    .accessMode("SHARED")
                    .createdBy(principal.userAccountId())
                    .updatedBy(principal.userAccountId())
                    .build());
        }
    }

    private StandardRoleResponse response(RbacPrincipal principal, Caller caller, StandardRole standard) {
        UUID tenantId = principal.tenantId();
        RoleDefinition copy = existing(tenantId, standard.getRoleCode());
        Set<String> defaults = defaultActions(standard.getRoleCode());
        Set<String> actions = copy != null ? currentActions(tenantId, copy) : defaults;
        String refusal = refusal(principal, caller, standard);
        long holders = copy == null ? 0 : userRoleAssignmentRepository
                .findByIdTenantIdAndRoleDefinitionIdAndStatus(tenantId, copy.getId().getRoleDefinitionId(), AssignmentStatus.ACTIVE)
                .stream().map(UserRoleAssignment::getUserAccountId).distinct().count();
        return new StandardRoleResponse(standard.getRoleCode(), standard.getRoleName(), refusal == null, refusal,
                List.copyOf(actions), refusal == null ? editableActions(principal, caller) : List.of(),
                !actions.equals(defaults), holders);
    }

    /** The permissions the owner holds and may give or take. The save request checks each one again. */
    private List<String> editableActions(RbacPrincipal principal, Caller caller) {
        Set<String> held = new TreeSet<>(PermissionEvaluatorService.TOP_POST_GAINED_ACTIONS);
        roleActionRepository
                .findByIdTenantIdAndRoleDefinitionId(principal.tenantId(), caller.assignment().getRoleDefinitionId())
                .forEach(row -> held.add(row.getActionCode()));
        return held.stream()
                .filter(code -> !PermissionEvaluatorService.STEP_IN_ONLY_ACTIONS.contains(code))
                .filter(code -> !PermissionEvaluatorService.isLockedForCustomRoles(code))
                .filter(code -> actionCatalogRepository.findById(code).map(a -> !a.isApprovalAction()).orElse(false))
                .toList();
    }

    private void record(RbacPrincipal principal, RoleDefinition role, String what) {
        auditLogService.record(AuditEventType.CUSTOM_ROLE_UPDATED, null, principal.userAccountId().toString(), null,
                "Standard role '" + role.getRoleCode() + "' (" + role.getId().getRoleDefinitionId() + ") " + what);
    }
}
