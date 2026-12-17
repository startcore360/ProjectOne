package com.edu360.api.rbac;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserAccountId;
import com.edu360.api.identity.UserAccountRepository;

import lombok.RequiredArgsConstructor;

/**
 * WHAT: lets an owner (School Admin, College Admin, University Admin or Management) hand a whole
 * area of work (today: Fees) to the people who hold a role, step in on it when needed, and take it
 * back (TPA-02, TPA-04).
 * WHY: a school owner starts by doing everything. When an accountant joins, the owner hands fees
 * over but must still be able to act when the accountant is away, and to take the work back.
 * HOW: handing over flips access_mode on that role's rows to HANDED_OVER; taking back flips it to
 * SHARED (both may act). PermissionEvaluatorService then asks the owner to step in. A step-in is one
 * append-only row per action with a written reason and a window of under 30 minutes. Nobody is ever
 * allowed to approve their own request; that rule is not touched here.
 */
@Service
@RequiredArgsConstructor
public class TenantHandoverService {

    /** The table allows at most 30 minutes; stay safely inside it so clock drift cannot break the row. */
    public static final int STEP_IN_MINUTES = 29;

    /** Areas of work that can be handed over as a unit. */
    private static final Map<String, Set<String>> GROUPS = Map.of(
            "fees", Set.of("FEE_POLICY_DATA_ENTER", "FEE_STRUCTURE_CREATE", "FEE_STRUCTURE_APPROVE",
                    "FEE_EXCEPTION_REQUEST", "FEE_EXCEPTION_APPROVE_FIRST", "FEE_EXCEPTION_APPROVE_PRINCIPAL",
                    "INSTALLMENT_SET", "SCHOLARSHIP_MANAGE", "SCHOLARSHIP_LIST_APPROVE", "CONCESSION_REQUEST",
                    "CONCESSION_APPROVE", "LATE_FEE_RULES_SET", "LATE_FEE_WAIVER_REQUEST", "LATE_FEE_WAIVER_APPROVE",
                    "PAYMENT_OFFLINE_RECORD", "RECEIPT_CANCEL_REQUEST", "RECEIPT_CANCEL_APPROVE", "PERIOD_LOCK",
                    "PERIOD_UNLOCK_REQUEST", "PERIOD_UNLOCK_APPROVE", "FEE_REMINDER_SEND", "DUES_STATUS_VIEW",
                    "DAILY_COLLECTION_REPORT_VIEW", "TALLY_EXPORT", "FEE_POLICY_SET"),
            "payroll", Set.of("SALARY_STRUCTURE_EDIT", "SALARY_INDIVIDUAL_VIEW",
                    "PAYROLL_GENERATE", "PAYROLL_VERIFY", "PAYROLL_APPROVE_TOTALS", "PAYROLL_TOTALS_VIEW"));

    private static final Map<String, String> LABELS = Map.of("fees", "Fees and collection", "payroll", "Salary and payroll");

    public record RoleOption(UUID roleDefinitionId, String roleName, int people, String mode) {}

    /** One step-in as the owner sees it: who, which area, why, and when it started and ended. */
    public record StepInEntry(String who, String area, String reason, Instant startedAt, Instant expiresAt) {}

    public record GroupState(String group, String label, boolean ownerMustStepIn, Instant stepInUntil,
            List<RoleOption> roles) {}

    private final RoleActionRepository roleActions;
    private final RoleDefinitionRepository roleDefinitions;
    private final UserRoleAssignmentRepository assignments;
    private final TenantStepInRepository stepIns;
    private final UserAccountRepository userAccounts;
    private final PermissionEvaluatorService permissions;
    private final AuditLogService audit;

    @Transactional(readOnly = true)
    public List<GroupState> list(RbacPrincipal caller) {
        requireOwner(caller);
        List<GroupState> result = new ArrayList<>();
        UUID ownRole = permissions.activeAssignment(caller).map(UserRoleAssignment::getRoleDefinitionId).orElse(null);
        for (Map.Entry<String, Set<String>> group : GROUPS.entrySet()) {
            List<RoleOption> options = new ArrayList<>();
            boolean handed = false;
            for (RoleDefinition role : roleDefinitions.findByIdTenantId(caller.tenantId())) {
                UUID roleId = role.getId().getRoleDefinitionId();
                if (roleId.equals(ownRole) || role.getStatus() != RoleDefinitionStatus.ACTIVE) continue;
                List<RoleAction> rows = roleActions.findByIdTenantIdAndRoleDefinitionId(caller.tenantId(), roleId).stream()
                        .filter(r -> group.getValue().contains(r.getActionCode())).toList();
                if (rows.isEmpty()) continue;
                boolean allHanded = rows.stream().allMatch(r -> "HANDED_OVER".equals(r.getAccessMode()));
                int people = assignments.findByIdTenantIdAndRoleDefinitionIdAndStatus(
                        caller.tenantId(), roleId, AssignmentStatus.ACTIVE).size();
                if (allHanded && people > 0) handed = true;
                options.add(new RoleOption(roleId, role.getRoleName(), people, allHanded ? "HANDED_OVER" : "SHARED"));
            }
            Instant until = openStepInUntil(caller, group.getValue());
            result.add(new GroupState(group.getKey(), LABELS.getOrDefault(group.getKey(), group.getKey()),
                    handed && until == null, until, options));
        }
        return result;
    }

    /** mode: HANDED_OVER = only that role's people act (owner steps in); SHARED = both may act (take back). */
    @Transactional
    public GroupState setMode(RbacPrincipal caller, String group, UUID roleDefinitionId, String mode) {
        requireOwner(caller);
        Set<String> actions = groupActions(group);
        if (!"HANDED_OVER".equals(mode) && !"SHARED".equals(mode)) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose either 'hand over' or 'share'.");
        }
        RoleDefinition role = roleDefinitions.findById(new RoleDefinitionId(caller.tenantId(), roleDefinitionId))
                .orElseThrow(() -> new ResourceNotFoundException("That role was not found in your institution."));
        if (role.getStatus() != RoleDefinitionStatus.ACTIVE) {
            throw new BusinessRuleViolationException("ROLE_NOT_ACTIVE",
                    "That role is not active, so work cannot be handed to it. Activate the role first, or choose another.");
        }
        UUID ownRole = permissions.activeAssignment(caller).map(UserRoleAssignment::getRoleDefinitionId).orElse(null);
        if (roleDefinitionId.equals(ownRole)) {
            throw new BusinessRuleViolationException("HANDOVER_TO_SELF", "You cannot hand work to your own role.");
        }
        List<RoleAction> rows = roleActions.findByIdTenantIdAndRoleDefinitionId(caller.tenantId(), roleDefinitionId).stream()
                .filter(r -> actions.contains(r.getActionCode())).toList();
        if (rows.isEmpty()) {
            throw new BusinessRuleViolationException("ROLE_HAS_NO_SUCH_WORK",
                    "'" + role.getRoleName() + "' does not do this kind of work yet. Choose a role such as an Accountant, "
                            + "or give the role these permissions first under Roles.");
        }
        for (RoleAction row : rows) {
            row.setAccessMode(mode);
            row.setUpdatedBy(caller.userAccountId());
            roleActions.save(row);
        }
        audit.record(AuditEventType.CUSTOM_ROLE_UPDATED, null, caller.userAccountId().toString(), null,
                ("HANDED_OVER".equals(mode) ? "Handed over " : "Shared (taken back) ") + group
                        + " work with role '" + role.getRoleCode() + "' (" + rows.size() + " actions).");
        return list(caller).stream().filter(g -> g.group().equalsIgnoreCase(group)).findFirst().orElseThrow();
    }

    /** Records a reason-backed step-in for every action of a group, or for one step-in-only action. */
    @Transactional
    public Instant stepIn(RbacPrincipal caller, String group, String actionCode, String reason) {
        requireOwner(caller);
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 5 || why.length() > 500) {
            throw new BusinessRuleViolationException("STEP_IN_REASON_REQUIRED",
                    "Please write a short reason (5 to 500 characters) so your team can see why you stepped in.");
        }
        Set<String> actions;
        if (group != null && !group.isBlank()) {
            actions = groupActions(group);
        } else if (actionCode != null && PermissionEvaluatorService.STEP_IN_ONLY_ACTIONS.contains(actionCode)) {
            actions = Set.of(actionCode);
        } else {
            throw new BusinessRuleViolationException("STEP_IN_NOT_ALLOWED",
                    "You can step in on Fees, or on marks, attendance or graduation.");
        }
        Instant expires = Instant.now().plus(STEP_IN_MINUTES, ChronoUnit.MINUTES);
        for (String action : actions) {
            stepIns.save(TenantStepIn.builder()
                    .id(new TenantStepInId(caller.tenantId(), UUID.randomUUID()))
                    .actorUserId(caller.userAccountId()).actionCode(action).reason(why).expiresAt(expires).build());
        }
        audit.record(AuditEventType.STEP_IN, null, caller.userAccountId().toString(), null,
                "Owner stepped in on " + (group != null && !group.isBlank() ? group : actionCode) + ": " + why);
        return expires;
    }

    /** The latest 50 step-ins of this institution, newest first. Owner only. */
    @Transactional(readOnly = true)
    public List<StepInEntry> history(RbacPrincipal caller) {
        requireOwner(caller);
        // A step-in on a whole area saves one row per action with the same person, reason and expiry.
        Map<String, List<TenantStepIn>> folded = new LinkedHashMap<>();
        for (TenantStepIn row : stepIns.findTop400ByIdTenantIdOrderByStartedAtDesc(caller.tenantId())) {
            folded.computeIfAbsent(row.getActorUserId() + "|" + row.getReason() + "|" + row.getExpiresAt(),
                    key -> new ArrayList<>()).add(row);
        }
        Map<UUID, String> names = new java.util.HashMap<>();
        List<StepInEntry> entries = new ArrayList<>();
        for (List<TenantStepIn> rows : folded.values()) {
            if (entries.size() == 50) break;
            TenantStepIn first = rows.get(0);
            String who = names.computeIfAbsent(first.getActorUserId(), id -> userAccounts
                    .findById(new UserAccountId(caller.tenantId(), id))
                    .map(u -> u.getDisplayName() != null && !u.getDisplayName().isBlank() ? u.getDisplayName() : "Former user")
                    .orElse("Former user"));
            entries.add(new StepInEntry(who, areaOf(rows), first.getReason(), first.getStartedAt(), first.getExpiresAt()));
        }
        return entries;
    }

    private String areaOf(List<TenantStepIn> rows) {
        Set<String> codes = new java.util.HashSet<>();
        rows.forEach(r -> codes.add(r.getActionCode()));
        for (Map.Entry<String, Set<String>> group : GROUPS.entrySet()) {
            if (codes.size() > 1 && group.getValue().containsAll(codes)) {
                return LABELS.getOrDefault(group.getKey(), group.getKey());
            }
        }
        String code = rows.get(0).getActionCode();
        return codes.size() == 1 ? code.toLowerCase().replace('_', ' ') : "Several actions";
    }

    private Instant openStepInUntil(RbacPrincipal caller, Set<String> actions) {
        Instant latest = null;
        Instant now = Instant.now();
        for (String action : actions) {
            for (TenantStepIn s : stepIns.findByIdTenantIdAndActorUserIdAndActionCodeAndExpiresAtAfter(
                    caller.tenantId(), caller.userAccountId(), action, now)) {
                if (latest == null || s.getExpiresAt().isAfter(latest)) latest = s.getExpiresAt();
            }
        }
        return latest;
    }

    private Set<String> groupActions(String group) {
        Set<String> actions = group == null ? null : GROUPS.get(group.toLowerCase());
        if (actions == null) {
            throw new ResourceNotFoundException("That area of work is not available for handover.");
        }
        return actions;
    }

    private void requireOwner(RbacPrincipal caller) {
        if (!permissions.isOwnerPost(caller)) {
            throw new UnauthorizedException(
                    "Only the owner of the institution can hand over work or step in. Sign in as the owner to do this.");
        }
    }
}
