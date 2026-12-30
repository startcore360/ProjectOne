package com.edu360.api.selfservice;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.UserRoleAssignment;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * WHAT: unpaid leave that waits for HR (LOSS_OF_PAY_CONFIRM, UD-52). The final approver approves the leave; the HR
 * Manager or School Admin then confirms its unpaid days; payroll of that month cannot be sent or approved before that.
 *
 * WHICH LEAVE: approved leave with app.leave_request.loss_of_pay_confirm_required. Only a final approval after migration
 * 174 sets it, so older approved leave never appears here and never stops a payroll.
 *
 * STAND-IN: nobody confirms their own leave, and a college has only one role with this right. So that a payroll is
 * never stuck for good, the Management, Admin or Principal of the institution may confirm - but only while no other
 * person holds the right there (V4-19: someone acts for a role that nobody holds).
 */
@Service
public class UnpaidLeaveService {
    static final String ACTION = "LOSS_OF_PAY_CONFIRM";
    static final Set<String> STAND_IN_ROLES = Set.of("MANAGEMENT", "UNIVERSITY_ADMIN", "COLLEGE_ADMIN", "SCHOOL_ADMIN",
            "PRINCIPAL_COLLEGE", "SCHOOL_PRINCIPAL");

    public record UnpaidLeave(UUID leaveRequestId, String staffName, String staffCode, String institutionName,
            String leaveTypeName, LocalDate startDate, LocalDate endDate, BigDecimal days, BigDecimal unpaidDays,
            Instant approvedAt, boolean canConfirm) {}

    private record Waiting(UUID id, UUID institutionId, UUID requester, BigDecimal unpaidDays) {}

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final AuditLogService audit;
    private InAppNotifier notifier;

    public UnpaidLeaveService(JdbcTemplate jdbc, PermissionEvaluatorService permissions, AuditLogService audit) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
    }

    @Autowired(required = false)
    public void setInAppNotifier(InAppNotifier notifier) { this.notifier = notifier; }

    /** Approved leave whose unpaid days are not confirmed yet, oldest first. */
    @Transactional(readOnly = true)
    public List<UnpaidLeave> waiting(UUID tenantId, UUID actorId, UUID requestedInstitution) {
        RbacPrincipal actor = new RbacPrincipal(tenantId, actorId);
        UserRoleAssignment active = permissions.activeAssignment(actor).orElseThrow(UnpaidLeaveService::denied);
        UUID institutionId = requestedInstitution != null ? requestedInstitution : active.getInstitutionId();
        if (!holdsRight(actor, institutionId, RbacTarget.NONE) && !standInRoleCovers(active, institutionId)) throw denied();
        return jdbc.query("""
                SELECT lr.leave_request_id,lr.institution_id,lr.requested_by_user_id,sp.full_name,sp.staff_code,
                       i.institution_name,lt.leave_name,lr.start_date,lr.end_date,lr.days_counted,lr.loss_of_pay_days,
                       ar.final_decided_at
                  FROM app.leave_request lr
                  JOIN app.staff_profile sp ON sp.tenant_id=lr.tenant_id AND sp.staff_profile_id=lr.for_staff_profile_id
                  JOIN app.leave_type lt ON lt.tenant_id=lr.tenant_id AND lt.leave_type_id=lr.leave_type_id
                  LEFT JOIN app.institution i ON i.tenant_id=lr.tenant_id AND i.institution_id=lr.institution_id
                  LEFT JOIN app.approval_request ar ON ar.tenant_id=lr.tenant_id AND ar.approval_request_id=lr.approval_request_id
                 WHERE lr.tenant_id=? AND (?::uuid IS NULL OR lr.institution_id=?::uuid) AND lr.status='APPROVED'
                   AND lr.loss_of_pay_confirm_required AND lr.loss_of_pay_confirmed_at IS NULL AND lr.loss_of_pay_days>0
                 ORDER BY lr.start_date,sp.full_name
                """, (rs, n) -> {
                    java.sql.Timestamp approved = rs.getTimestamp("final_decided_at");
                    return new UnpaidLeave(rs.getObject("leave_request_id", UUID.class), rs.getString("full_name"),
                            rs.getString("staff_code"), rs.getString("institution_name"), rs.getString("leave_name"),
                            rs.getDate("start_date").toLocalDate(), rs.getDate("end_date").toLocalDate(),
                            rs.getBigDecimal("days_counted"), rs.getBigDecimal("loss_of_pay_days"),
                            approved == null ? null : approved.toInstant(),
                            mayConfirm(actor, active, rs.getObject("institution_id", UUID.class),
                                    rs.getObject("requested_by_user_id", UUID.class)));
                }, tenantId, institutionId, institutionId);
    }

    @Transactional
    public void confirm(UUID tenantId, UUID actorId, UUID leaveRequestId) {
        Map<String, Object> row = jdbc.queryForList("""
                SELECT institution_id,requested_by_user_id,status,loss_of_pay_days,loss_of_pay_confirmed_at,
                       loss_of_pay_confirm_required
                  FROM app.leave_request
                 WHERE tenant_id=? AND leave_request_id=? AND for_staff_profile_id IS NOT NULL FOR UPDATE
                """, tenantId, leaveRequestId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Leave request not found"));
        UUID institutionId = (UUID) row.get("institution_id");
        UUID requester = (UUID) row.get("requested_by_user_id");
        RbacPrincipal actor = new RbacPrincipal(tenantId, actorId);
        if (actorId.equals(requester)) {
            throw new UnauthorizedException("You cannot confirm your own unpaid leave. Ask another person with this right.");
        }
        UserRoleAssignment active = permissions.activeAssignment(actor).orElseThrow(UnpaidLeaveService::denied);
        if (!mayConfirm(actor, active, institutionId, requester)) throw denied();
        if (!"APPROVED".equals(row.get("status"))) {
            throw new BusinessRuleViolationException("LOSS_OF_PAY_LEAVE_NOT_APPROVED",
                    "Unpaid days are confirmed after the leave is approved. This leave is not approved.");
        }
        BigDecimal unpaid = (BigDecimal) row.get("loss_of_pay_days");
        if (row.get("loss_of_pay_confirmed_at") != null) {
            throw new BusinessRuleViolationException("LOSS_OF_PAY_ALREADY_CONFIRMED",
                    "The unpaid days of this leave are already confirmed. Refresh the page.");
        }
        if (unpaid == null || unpaid.signum() <= 0 || !Boolean.TRUE.equals(row.get("loss_of_pay_confirm_required"))) {
            throw new BusinessRuleViolationException("LOSS_OF_PAY_NOT_REQUIRED", "This leave has no unpaid days to confirm.");
        }
        jdbc.update("""
                UPDATE app.leave_request SET loss_of_pay_confirmed_by=?,loss_of_pay_confirmed_at=now(),updated_by=?
                 WHERE tenant_id=? AND leave_request_id=?
                """, actorId, actorId, tenantId, leaveRequestId);
        audit.record(new AuditEntry(AuditEventType.APPROVAL, ACTION, "LEAVE_REQUEST", leaveRequestId, institutionId,
                Map.of("unpaid_days_confirmed", false),
                Map.of("unpaid_days_confirmed", true, "unpaid_days", unpaid), 1, "F", "SUCCESS"));
    }

    /** Tells the people who may confirm that a leave with unpaid days was approved. Best effort, never stops approval. */
    public void notifyConfirmers(UUID tenantId, UUID institutionId, UUID leaveRequestId, UUID staffUserId, UUID approverId) {
        if (notifier == null) return;
        List<UUID> people = holders(tenantId, institutionId, staffUserId);
        if (people.isEmpty()) people = standIns(tenantId, institutionId, staffUserId);
        for (UUID person : people) {
            notifier.notify(tenantId, person, institutionId, "UNPAID_LEAVE_TO_CONFIRM", "Unpaid leave to confirm",
                    "A leave with unpaid days was approved. Confirm the unpaid days before payroll is sent for approval.",
                    "UNPAID_LEAVE", leaveRequestId, approverId, "NORMAL", "unpaid-leave-" + leaveRequestId + "-" + person);
        }
    }

    private boolean mayConfirm(RbacPrincipal actor, UserRoleAssignment active, UUID institutionId, UUID requester) {
        if (actor.userAccountId().equals(requester)) return false;
        if (holdsRight(actor, institutionId, RbacTarget.of(requester))) return true;
        return standInRoleCovers(active, institutionId) && holders(actor.tenantId(), institutionId, requester).isEmpty();
    }

    private boolean holdsRight(RbacPrincipal actor, UUID institutionId, RbacTarget target) {
        return permissions.can(actor, ACTION, permissions.targetScope(actor, institutionId, null), target).allowed();
    }

    private static boolean standInRoleCovers(UserRoleAssignment active, UUID institutionId) {
        String role = TenantContext.isSet() ? TenantContext.currentActiveRoleCode() : null;
        return role != null && STAND_IN_ROLES.contains(role)
                && (active.getScopeType() == ScopeType.TENANT
                    || (active.getScopeType() == ScopeType.INSTITUTION && institutionId != null
                        && institutionId.equals(active.getInstitutionId())));
    }

    /** Everyone except the person on leave who holds LOSS_OF_PAY_CONFIRM for this institution today. */
    private List<UUID> holders(UUID tenantId, UUID institutionId, UUID except) {
        return people(tenantId, institutionId, except, """
                EXISTS (SELECT 1 FROM app.role_action ra WHERE ra.tenant_id=ura.tenant_id
                          AND ra.role_definition_id=ura.role_definition_id AND ra.action_code='LOSS_OF_PAY_CONFIRM')""");
    }

    private List<UUID> standIns(UUID tenantId, UUID institutionId, UUID except) {
        return people(tenantId, institutionId, except,
                "rd.role_code IN ('" + String.join("','", STAND_IN_ROLES) + "')");
    }

    private List<UUID> people(UUID tenantId, UUID institutionId, UUID except, String which) {
        List<UUID> rows = jdbc.query("""
                SELECT DISTINCT ura.user_account_id
                  FROM app.user_role_assignment ura
                  JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
                  JOIN app.user_account ua ON ua.tenant_id=ura.tenant_id AND ua.user_account_id=ura.user_account_id
                 WHERE ura.tenant_id=? AND ura.status='ACTIVE' AND rd.status='ACTIVE' AND ua.status='ACTIVE'
                   AND ura.user_account_id IS DISTINCT FROM ?::uuid
                   AND (ura.effective_from IS NULL OR ura.effective_from<=now())
                   AND (ura.effective_to IS NULL OR ura.effective_to>now())
                   AND (ura.scope_type='TENANT' OR (ura.scope_type='INSTITUTION' AND ura.institution_id=?::uuid))
                   AND """ + " " + which, (rs, n) -> rs.getObject(1, UUID.class), tenantId, except, institutionId);
        return new ArrayList<>(new LinkedHashSet<>(rows));
    }

    private static UnauthorizedException denied() {
        return new UnauthorizedException("Only the HR Manager or the School Admin confirms unpaid leave days.");
    }
}
