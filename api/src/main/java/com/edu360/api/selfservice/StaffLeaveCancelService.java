package com.edu360.api.selfservice;

import com.edu360.api.academic.service.SubstituteService;
import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.studentleave.StudentLeaveChain;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * WHAT: cancelling a leave after it was sent, with a reason.
 *   - the staff member: own waiting or approved leave, before its first day (LEAVE_CANCEL_OWN);
 *   - the final approver: a leave that reached them, also after it started, staff and student leave alike.
 * A student or parent cancels a waiting request on the student leave screen (StudentLeaveService); that is unchanged.
 *
 * WHAT IS UNDONE: staff leave - the days go back to the balance, the leave cover ends, linked substitutes end. Student
 * leave - "On approved leave" in the register becomes "Absent" again (not in a locked term).
 *
 * PAYROLL: a leave of a month whose payroll is approved, locked or paid cannot be cancelled. If that month's payroll is
 * only prepared or waiting for approval, the answer names the month, because its lines are not worked out again.
 */
@Service
public class StaffLeaveCancelService {
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    private static final int LIST_LIMIT = 200;

    /** Months whose prepared payroll still has the old leave in it, in words ("December 2026"). */
    public record CancelResult(List<String> payrollMonthsToCheck) {}

    public record CancellableLeave(UUID leaveRequestId, String kind, String personName, String leaveTypeName,
            LocalDate startDate, LocalDate endDate, String unit, BigDecimal days) {}

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final ApprovalRequestRepository approvalRequests;
    private final ApprovalStepRepository approvalSteps;
    private final ApprovalInboxService approvals;
    private final AuditLogService audit;
    private InAppNotifier notifier;
    private SubstituteService substitutes;

    public StaffLeaveCancelService(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            ApprovalRequestRepository approvalRequests, ApprovalStepRepository approvalSteps,
            ApprovalInboxService approvals, AuditLogService audit) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.approvalRequests = approvalRequests;
        this.approvalSteps = approvalSteps;
        this.approvals = approvals;
        this.audit = audit;
    }

    @Autowired(required = false)
    public void setInAppNotifier(InAppNotifier notifier) { this.notifier = notifier; }

    /** Ends the substitutes that were set for this leave, in the same transaction. */
    @Autowired(required = false)
    public void setSubstituteService(SubstituteService substitutes) { this.substitutes = substitutes; }

    @Transactional
    public CancelResult cancelOwn(UUID tenantId, UUID actorId, UUID leaveRequestId, String rawReason) {
        String reason = requireReason(rawReason);
        Map<String, Object> row = lockedRequest(tenantId, leaveRequestId);
        if (!actorId.equals(row.get("requested_by_user_id")) || row.get("for_staff_profile_id") == null) {
            throw new ResourceNotFoundException("Leave request not found");
        }
        RbacPrincipal actor = new RbacPrincipal(tenantId, actorId);
        permissions.authorize(actor, "LEAVE_CANCEL_OWN", permissions.ownScope(actor), RbacTarget.NONE);
        if (!List.of("PENDING", "BLOCKED", "APPROVED").contains(row.get("status"))) throw notCancellable();
        if (!date(row, "start_date").isAfter(LocalDate.now())) {
            throw new BusinessRuleViolationException("FINAL_APPROVER_REQUIRED",
                    "This leave has started, so you cannot cancel it yourself. Ask the person who gave the final approval to cancel it.");
        }
        CancelResult result = cancel(tenantId, actorId, row, reason, "LEAVE_CANCEL_OWN");
        if (notifier != null && "APPROVED".equals(row.get("status"))) {
            UUID approver = lastApprover(tenantId, (UUID) row.get("approval_request_id"));
            if (approver != null && !approver.equals(actorId)) {
                tell(tenantId, approver, row, "APPROVED_LEAVE", actorId, "A leave you approved was cancelled",
                        "The staff member cancelled it before it started. Reason: " + reason);
            }
        }
        return result;
    }

    @Transactional
    public CancelResult cancelByFinalApprover(UUID tenantId, UUID actorId, UUID leaveRequestId, String rawReason) {
        String reason = requireReason(rawReason);
        Map<String, Object> row = lockedRequest(tenantId, leaveRequestId);
        ApprovalRequest approval = approvalRequests
                .findByIdTenantIdAndIdApprovalRequestId(tenantId, (UUID) row.get("approval_request_id"))
                .orElseThrow(() -> new ResourceNotFoundException("Leave request not found"));
        if (actorId.equals(row.get("requested_by_user_id"))) {
            throw new UnauthorizedException("You cannot cancel your own leave as its approver.");
        }
        if (!approvals.isFinalApprover(tenantId, actorId, approval)) {
            throw new UnauthorizedException("Only the final approver of this leave can cancel it.");
        }
        if (!List.of("PENDING", "APPROVED").contains(row.get("status"))) throw notCancellable();
        List<ApprovalStep> steps = steps(tenantId, approval.getId().getApprovalRequestId());
        CancelResult result = cancel(tenantId, actorId, row, reason,
                ApprovalInboxService.resolveApprovalAction(approval, steps.get(steps.size() - 1)));
        if (notifier != null) {
            tell(tenantId, (UUID) row.get("requested_by_user_id"), row,
                    StudentLeaveChain.isStudentLeaveProcess((String) row.get("process_code")) ? "STUDENT_LEAVE_REQUEST" : "LEAVE_REQUEST",
                    actorId, "Your leave was cancelled",
                    "The final approver cancelled it. Reason: " + reason);
        }
        return result;
    }

    /** Approved leave this person gave (or may give) the final approval for: running, coming, or ended in the last 60 days. */
    @Transactional(readOnly = true)
    public List<CancellableLeave> cancellableByFinalApprover(UUID tenantId, UUID actorId) {
        String activeRole = TenantContext.isSet() ? TenantContext.currentActiveRoleCode() : null;
        record Candidate(CancellableLeave leave, UUID approvalId) {}
        // The SQL only narrows the list; ApprovalInboxService decides, with the same rule as cancelling.
        List<Candidate> candidates = jdbc.query("""
                SELECT lr.leave_request_id,lr.approval_request_id,lr.for_enrollment_id,
                       COALESCE(sp.full_name,st.full_name) AS person_name,lt.leave_name,lr.start_date,lr.end_date,
                       lr.unit,lr.days_counted
                  FROM app.leave_request lr
                  JOIN app.leave_type lt ON lt.tenant_id=lr.tenant_id AND lt.leave_type_id=lr.leave_type_id
                  JOIN LATERAL (SELECT s.approver_role_code,s.approver_user_id,s.acted_by_user_id FROM app.approval_step s
                                 WHERE s.tenant_id=lr.tenant_id AND s.approval_request_id=lr.approval_request_id
                                 ORDER BY s.step_no DESC LIMIT 1) last ON true
                  LEFT JOIN app.staff_profile sp ON sp.tenant_id=lr.tenant_id AND sp.staff_profile_id=lr.for_staff_profile_id
                  LEFT JOIN app.student_enrollment e ON e.tenant_id=lr.tenant_id AND e.enrollment_id=lr.for_enrollment_id
                  LEFT JOIN app.student_profile st ON st.tenant_id=e.tenant_id AND st.student_profile_id=e.student_profile_id
                 WHERE lr.tenant_id=? AND lr.status='APPROVED' AND lr.end_date>=current_date-60
                   AND lr.requested_by_user_id<>?
                   AND (last.approver_role_code=? OR last.approver_user_id=? OR last.acted_by_user_id=?)
                 ORDER BY lr.start_date DESC,person_name LIMIT ?
                """, (rs, n) -> new Candidate(new CancellableLeave(rs.getObject("leave_request_id", UUID.class),
                    rs.getObject("for_enrollment_id") == null ? "STAFF" : "STUDENT", rs.getString("person_name"),
                    rs.getString("leave_name"), rs.getDate("start_date").toLocalDate(), rs.getDate("end_date").toLocalDate(),
                    rs.getString("unit"), rs.getBigDecimal("days_counted")), rs.getObject("approval_request_id", UUID.class)),
                tenantId, actorId, activeRole, actorId, actorId, LIST_LIMIT);
        List<CancellableLeave> mine = new ArrayList<>();
        for (Candidate candidate : candidates) {
            ApprovalRequest approval = approvalRequests
                    .findByIdTenantIdAndIdApprovalRequestId(tenantId, candidate.approvalId()).orElse(null);
            if (approval != null && approvals.isFinalApprover(tenantId, actorId, approval)) mine.add(candidate.leave());
        }
        return mine;
    }

    private CancelResult cancel(UUID tenantId, UUID actorId, Map<String, Object> row, String reason, String action) {
        UUID leaveRequestId = (UUID) row.get("leave_request_id");
        UUID approvalId = (UUID) row.get("approval_request_id");
        boolean approved = "APPROVED".equals(row.get("status"));
        boolean staff = row.get("for_staff_profile_id") != null;
        List<String> payrollToCheck = List.of();
        if (approved && staff) {
            payrollToCheck = checkPayroll(tenantId, row);
            returnBalance(tenantId, actorId, row);
            // Before the leave changes: the guard of app.leave_delegation (60) accepts changes only on approved leave.
            jdbc.update("UPDATE app.leave_delegation SET status='CANCELLED',updated_by=? WHERE tenant_id=? AND leave_request_id=? AND status='ACTIVE'",
                    actorId, tenantId, leaveRequestId);
            if (substitutes != null) substitutes.endForLeave(tenantId, leaveRequestId, actorId);
        }
        jdbc.update("""
                UPDATE app.leave_request SET status='CANCELLED',cancelled_at=now(),cancelled_by=?,cancel_reason=?,updated_by=?
                 WHERE tenant_id=? AND leave_request_id=?
                """, actorId, reason, actorId, tenantId, leaveRequestId);
        jdbc.update("""
                UPDATE app.approval_request SET status='CANCELLED',final_decided_at=now(),updated_by=?
                 WHERE tenant_id=? AND approval_request_id=? AND status IN ('PENDING','BLOCKED','APPROVED')
                """, actorId, tenantId, approvalId);
        jdbc.update("""
                UPDATE app.approval_step SET decision='SKIPPED',skip_reason='Leave request cancelled',
                       acted_by_user_id=?,acted_active_role=?,decided_at=now(),updated_by=?
                 WHERE tenant_id=? AND approval_request_id=? AND decision='PENDING'
                """, actorId, TenantContext.currentActiveRoleCode(), actorId, tenantId, approvalId);
        if (approved && !staff) {
            jdbc.queryForObject("SELECT app.fn_student_leave_undo_attendance(?,?,?)", Integer.class,
                    tenantId, leaveRequestId, actorId);
        }
        // The written reason stays on the leave: the audit log refuses free text that looks like a contact detail.
        audit.record(new AuditEntry(AuditEventType.EDIT, action, "LEAVE_REQUEST", leaveRequestId,
                (UUID) row.get("institution_id"), Map.of("status", row.get("status")), Map.of("status", "CANCELLED"),
                1, "P", "SUCCESS"));
        return new CancelResult(payrollToCheck);
    }

    /** Refuses when a month of the leave is approved, locked or paid; returns the months that are prepared or sent. */
    private List<String> checkPayroll(UUID tenantId, Map<String, Object> row) {
        List<String> toCheck = new ArrayList<>();
        List<Map<String, Object>> runs = jdbc.queryForList("""
                SELECT r.payroll_month,r.status FROM app.payroll_run r
                 WHERE r.tenant_id=? AND r.payroll_month BETWEEN ? AND ?
                   AND (r.institution_id=? OR EXISTS (SELECT 1 FROM app.payroll_line l WHERE l.tenant_id=r.tenant_id
                          AND l.payroll_run_id=r.payroll_run_id AND l.staff_profile_id=?))
                 ORDER BY r.payroll_month FOR SHARE OF r
                """, tenantId, Date.valueOf(date(row, "start_date").withDayOfMonth(1)),
                Date.valueOf(date(row, "end_date").withDayOfMonth(1)), row.get("institution_id"), row.get("for_staff_profile_id"));
        for (Map<String, Object> run : runs) {
            String month = YearMonth.from(((Date) run.get("payroll_month")).toLocalDate()).format(MONTH);
            if (!List.of("DRAFT", "SUBMITTED").contains(run.get("status"))) {
                throw new BusinessRuleViolationException("LEAVE_PAYROLL_APPROVED",
                        "The payroll of " + month + " is already approved, so this leave cannot be cancelled. "
                                + "Ask HR to correct the pay in a later month.");
            }
            if (!toCheck.contains(month)) toCheck.add(month);
        }
        return toCheck;
    }

    private void returnBalance(UUID tenantId, UUID actorId, Map<String, Object> row) {
        Map<String, Object> type = jdbc.queryForMap(
                "SELECT tracks_balance,is_loss_of_pay FROM app.leave_type WHERE tenant_id=? AND leave_type_id=?",
                tenantId, row.get("leave_type_id"));
        BigDecimal taken = ((BigDecimal) row.get("days_counted")).subtract((BigDecimal) row.get("loss_of_pay_days"));
        if (!Boolean.TRUE.equals(type.get("tracks_balance")) || Boolean.TRUE.equals(type.get("is_loss_of_pay"))
                || taken.signum() <= 0) {
            return;
        }
        LocalDate start = date(row, "start_date");
        int leaveYear = leaveYear(tenantId, row, start);
        // The leave year of the policy first. If the start month of the year was changed after the approval, the days
        // were taken from the neighbouring year; a balance that has at least these days used is that one.
        List<Map<String, Object>> balances = jdbc.queryForList("""
                SELECT leave_balance_id,balance_state FROM app.leave_balance
                 WHERE tenant_id=? AND staff_profile_id=? AND leave_type_id=? AND leave_year IN (?,?)
                 ORDER BY (used_days>=?) DESC,(leave_year=?) DESC,(balance_state='ACTIVE') DESC LIMIT 1 FOR UPDATE
                """, tenantId, row.get("for_staff_profile_id"), row.get("leave_type_id"), start.getYear(),
                start.getYear() - 1, taken, leaveYear);
        if (balances.isEmpty() || !"ACTIVE".equals(balances.get(0).get("balance_state"))) {
            throw new BusinessRuleViolationException("LEAVE_BALANCE_REVIEW_REQUIRED",
                    "The days of this leave cannot be given back, because the leave balance needs a check first. Ask your Admin to check it.");
        }
        jdbc.update("UPDATE app.leave_balance SET used_days=GREATEST(0,used_days-?),updated_by=? WHERE tenant_id=? AND leave_balance_id=?",
                taken, actorId, tenantId, balances.get(0).get("leave_balance_id"));
    }

    /** Works for a policy or leave type that was switched off after the approval; April when no policy is left. */
    private int leaveYear(UUID tenantId, Map<String, Object> row, LocalDate date) {
        List<Integer> months = jdbc.query("""
                SELECT p.leave_year_start_month FROM app.staff_leave_policy p
                  JOIN app.staff_profile sp ON sp.tenant_id=p.tenant_id AND sp.staff_profile_id=?
                 WHERE p.tenant_id=? AND p.institution_id=? AND p.leave_type_id=?
                 ORDER BY (p.staff_category=sp.staff_category) DESC NULLS LAST,p.is_active DESC,p.updated_at DESC LIMIT 1
                """, (rs, n) -> rs.getInt(1), row.get("for_staff_profile_id"), tenantId, row.get("institution_id"),
                row.get("leave_type_id"));
        int startMonth = months.isEmpty() ? 4 : months.get(0);
        return date.getMonthValue() >= startMonth ? date.getYear() : date.getYear() - 1;
    }

    private Map<String, Object> lockedRequest(UUID tenantId, UUID leaveRequestId) {
        return jdbc.queryForList("""
                SELECT leave_request_id,institution_id,requested_by_user_id,for_staff_profile_id,for_enrollment_id,
                       leave_type_id,start_date,end_date,days_counted,loss_of_pay_days,approval_request_id,process_code,status
                  FROM app.leave_request WHERE tenant_id=? AND leave_request_id=? AND status<>'DRAFT' FOR UPDATE
                """, tenantId, leaveRequestId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Leave request not found"));
    }

    private List<ApprovalStep> steps(UUID tenantId, UUID approvalId) {
        return approvalSteps.findByIdTenantIdAndApprovalRequestIdOrderByStepNoAsc(tenantId, approvalId);
    }

    private UUID lastApprover(UUID tenantId, UUID approvalId) {
        List<ApprovalStep> all = steps(tenantId, approvalId);
        return all.isEmpty() ? null : all.get(all.size() - 1).getActedByUserId();
    }

    /** entity is what the message opens: the reader's own leave, or the list of leave they approved. */
    private void tell(UUID tenantId, UUID person, Map<String, Object> row, String entity, UUID actorId, String title,
            String body) {
        UUID id = (UUID) row.get("leave_request_id");
        notifier.notify(tenantId, person, (UUID) row.get("institution_id"), "LEAVE_CANCELLED", title, body,
                entity, id, actorId, "NORMAL", "leave-cancelled-" + id + "-" + person);
    }

    private static String requireReason(String raw) {
        String reason = raw == null ? "" : raw.trim();
        if (reason.length() < 5 || reason.length() > 500) {
            throw new BusinessRuleViolationException("CANCEL_REASON_REQUIRED",
                    "Write why the leave is cancelled, in 5 to 500 characters.", "reason");
        }
        return reason;
    }

    private static LocalDate date(Map<String, Object> row, String column) {
        return ((Date) row.get(column)).toLocalDate();
    }

    private static BusinessRuleViolationException notCancellable() {
        return new BusinessRuleViolationException("LEAVE_NOT_CANCELLABLE",
                "Only a leave that is waiting or approved can be cancelled. Refresh the page to see its status.");
    }
}
