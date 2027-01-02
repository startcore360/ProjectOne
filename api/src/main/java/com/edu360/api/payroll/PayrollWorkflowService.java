package com.edu360.api.payroll;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalCountPublisher;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;

/** Submit, lock, pay and request a reason-backed unlock for an institution payroll run. */
@Service
public class PayrollWorkflowService {
    private final JdbcTemplate jdbc;
    private final PayrollOwnerAccessGuard access;
    private final AuditLogService audit;
    private ApprovalCountPublisher approvalCounts;

    public PayrollWorkflowService(JdbcTemplate jdbc, PayrollOwnerAccessGuard access, AuditLogService audit) {
        this.jdbc = jdbc; this.access = access; this.audit = audit;
    }

    @Autowired(required = false)
    public void setApprovalCountPublisher(ApprovalCountPublisher publisher) { this.approvalCounts = publisher; }

    private com.edu360.api.approval.StandaloneSchoolApprovals standaloneApprovals;

    /** Standalone-school approval chain (decision TPA-16). Optional so existing callers and tests are unchanged. */
    @Autowired(required = false)
    public void setStandaloneSchoolApprovals(com.edu360.api.approval.StandaloneSchoolApprovals approvals) {
        this.standaloneApprovals = approvals;
    }

    private com.edu360.api.approval.StandaloneCollegeApprovals collegeApprovals;

    /** Standalone-college approval ladder (decision TPA-16). Optional so existing callers and tests are unchanged. */
    @Autowired(required = false)
    public void setStandaloneCollegeApprovals(com.edu360.api.approval.StandaloneCollegeApprovals approvals) {
        this.collegeApprovals = approvals;
    }

    /**
     * Approver roles for a standalone school (MONEY chain) or a standalone college (HR Manager verifies, then the
     * MONEY chain), or null for every other tenant type (legacy path).
     */
    private java.util.List<String> standaloneRoles(UUID tenantId, UUID institutionId, String activeRole) {
        java.util.List<String> roles = standaloneApprovals == null ? null
                : standaloneApprovals.stepRoles(tenantId, institutionId,
                        com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind.MONEY, activeRole);
        if (roles == null && collegeApprovals != null) {
            roles = collegeApprovals.hrThenMoneyStepRoles(tenantId, institutionId, activeRole);
        }
        return roles;
    }

    private void insertStandaloneSteps(UUID tenantId, UUID approvalId, java.util.List<String> roles, UUID actor,
            java.time.OffsetDateTime now) {
        if (standaloneApprovals != null) {
            standaloneApprovals.insertSteps(tenantId, approvalId, roles, actor, now);
        } else {
            collegeApprovals.insertSteps(tenantId, approvalId, roles, actor, now);
        }
    }

    @Transactional
    public WorkflowResult submit(UUID tenantId, TenantPrincipal principal, UUID institutionId, UUID runId) {
        Run run = run(tenantId, institutionId, runId);
        authorise(principal, institutionId, "PAYROLL_GENERATE");
        if (!"DRAFT".equals(run.status())) {
            throw new BusinessRuleViolationException("PAYROLL_NOT_DRAFT",
                    "Only a draft payroll can be submitted. Refresh the page to see its current status.");
        }
        Integer lines = jdbc.queryForObject("""
                SELECT count(*) FROM app.payroll_line WHERE tenant_id=? AND payroll_run_id=?
                """, Integer.class, tenantId, runId);
        if (lines == null || lines == 0) {
            throw new BusinessRuleViolationException("PAYROLL_PREVIEW_REQUIRED",
                    "There are no staff salary lines to approve. Check approved salary assignments and attendance first.");
        }
        UnpaidLeaveGate.requireConfirmed(jdbc, tenantId, runId, "send the payroll for approval");
        String activeRole = activeRole();
        java.util.List<String> standaloneRoles = standaloneRoles(tenantId, institutionId, activeRole);
        String approverRole = standaloneRoles != null ? standaloneRoles.get(0)
                : approverRole(tenantId, institutionId, run.institutionType(), activeRole);
        UUID approvalId = UUID.randomUUID();
        java.time.OffsetDateTime now = com.edu360.api.time.SqlTime.nowUtc();
        jdbc.update("""
                INSERT INTO app.approval_request
                  (tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,
                   requested_by_user_id,requester_active_role,status,current_step_no,created_at,created_by,
                   updated_at,updated_by,row_version)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,1)
                """, tenantId, approvalId, institutionId,
                "PAYROLL_RUN_" + (isSchool(run.institutionType()) ? "SCHOOL" : "COLLEGE"),
                "PAYROLL_RUN", runId, principal.userAccountId(), activeRole, "PENDING", 1,
                now, principal.userAccountId(), now, principal.userAccountId());
        if (standaloneRoles != null) {
            insertStandaloneSteps(tenantId, approvalId, standaloneRoles, principal.userAccountId(), now);
        } else {
            jdbc.update("""
                INSERT INTO app.approval_step
                  (tenant_id,approval_step_id,approval_request_id,step_no,approver_role_code,decision,
                   created_at,created_by,updated_at,updated_by,row_version)
                VALUES (?,?,?,?,?,?,?,?,?,?,1)
                """, tenantId, UUID.randomUUID(), approvalId, 1, approverRole, "PENDING",
                now, principal.userAccountId(), now, principal.userAccountId());
        }
        int changed = jdbc.update("""
                UPDATE app.payroll_run
                   SET status='SUBMITTED',submitted_at=now(),approval_request_id=?,row_version=row_version+1
                 WHERE tenant_id=? AND payroll_run_id=? AND status='DRAFT'
                """, approvalId, tenantId, runId);
        if (changed != 1) throw new BusinessRuleViolationException("PAYROLL_CHANGED",
                "This payroll changed while you were submitting it. Refresh the page and try again.");
        if (approvalCounts != null) approvalCounts.publishForRole(tenantId, institutionId, approverRole);
        audit.record(AuditEventType.APPROVAL, null, principal.userAccountId().toString(), null,
                "Payroll run submitted for independent approval.");
        return new WorkflowResult(runId, "SUBMITTED", standaloneRoles != null
                ? "Payroll was sent for approval to " + com.edu360.api.approval.StandaloneSchoolApprovals.chainWords(standaloneRoles)
                        + ". You will be able to lock it after approval."
                : "Payroll is waiting for a different authorised approver. You will be able to lock it after approval.");
    }

    @Transactional
    public WorkflowResult lock(UUID tenantId, TenantPrincipal principal, UUID institutionId, UUID runId) {
        Run run = run(tenantId, institutionId, runId);
        authorise(principal, institutionId, "PAYROLL_VERIFY");
        if (!"APPROVED".equals(run.status())) {
            throw new BusinessRuleViolationException("PAYROLL_NOT_APPROVED",
                    "Only an approved payroll can be locked. Ask the assigned approver to finish their decision first.");
        }
        int changed = jdbc.update("""
                UPDATE app.payroll_run SET status='LOCKED',locked_at=now(),finalised_by=?,row_version=row_version+1
                 WHERE tenant_id=? AND payroll_run_id=? AND status='APPROVED'
                """, principal.userAccountId(), tenantId, runId);
        if (changed != 1) throw new BusinessRuleViolationException("PAYROLL_CHANGED",
                "This payroll changed while you were locking it. Refresh the page and try again.");
        List<LedgerLine> lines = jdbc.query("""
                SELECT payroll_line_id,staff_profile_id,gross_amount,deductions,loss_of_pay_amount,net_amount
                  FROM app.payroll_line WHERE tenant_id=? AND payroll_run_id=?
                """, (rs, row) -> new LedgerLine(rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class), rs.getBigDecimal(3), rs.getBigDecimal(4),
                    rs.getBigDecimal(5), rs.getBigDecimal(6)), tenantId, runId);
        for (LedgerLine line : lines) {
            appendLedger(tenantId, institutionId, runId, line, "GROSS", line.gross(), principal.userAccountId(), "LOCK");
            appendLedger(tenantId, institutionId, runId, line, "DEDUCTIONS", line.deductions(), principal.userAccountId(), "LOCK");
            appendLedger(tenantId, institutionId, runId, line, "LOSS_OF_PAY", line.lossOfPay(), principal.userAccountId(), "LOCK");
            appendLedger(tenantId, institutionId, runId, line, "NET_PAYABLE", line.net(), principal.userAccountId(), "LOCK");
        }
        audit.record(AuditEventType.APPROVAL, null, principal.userAccountId().toString(), null,
                "Payroll month locked after approval.");
        return new WorkflowResult(runId, "LOCKED",
                "Payroll is locked. Changes now require an unlock request with a reason.");
    }

    @Transactional
    public WorkflowResult markPaid(UUID tenantId, TenantPrincipal principal, UUID institutionId,
            UUID runId, PaymentRequest request) {
        Run run = run(tenantId, institutionId, runId);
        authorise(principal, institutionId, "PAYROLL_VERIFY");
        if (!"LOCKED".equals(run.status())) {
            throw new BusinessRuleViolationException("PAYROLL_NOT_LOCKED",
                    "Only a locked payroll can be marked paid. Lock the approved month first.");
        }
        if (request == null || request.paymentReference() == null || request.paymentReference().isBlank()
                || request.paymentDate() == null) {
            throw new IllegalArgumentException("Enter the payment reference and payment date before marking payroll paid.");
        }
        int changed = jdbc.update("""
                UPDATE app.payroll_run
                   SET status='PAID',paid_at=now(),payment_reference=?,payment_date=?,row_version=row_version+1
                 WHERE tenant_id=? AND payroll_run_id=? AND status='LOCKED'
                """, request.paymentReference().trim(), request.paymentDate(), tenantId, runId);
        if (changed != 1) throw new BusinessRuleViolationException("PAYROLL_CHANGED",
                "This payroll changed while you were recording payment. Refresh the page and try again.");
        List<LedgerLine> lines = jdbc.query("""
                SELECT payroll_line_id,staff_profile_id,gross_amount,deductions,loss_of_pay_amount,net_amount
                  FROM app.payroll_line WHERE tenant_id=? AND payroll_run_id=?
                """, (rs, row) -> new LedgerLine(rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class), rs.getBigDecimal(3), rs.getBigDecimal(4),
                    rs.getBigDecimal(5), rs.getBigDecimal(6)), tenantId, runId);
        for (LedgerLine line : lines) {
            appendLedger(tenantId, institutionId, runId, line, "PAYMENT", line.net(),
                    principal.userAccountId(), request.paymentReference().trim());
        }
        audit.record(AuditEventType.APPROVAL, null, principal.userAccountId().toString(), null,
                "Payroll payment reference and date recorded.");
        return new WorkflowResult(runId, "PAID", "Payroll is marked paid and its payment reference is recorded.");
    }

    @Transactional
    public WorkflowResult requestUnlock(UUID tenantId, TenantPrincipal principal, UUID institutionId,
            UUID runId, UnlockRequest request) {
        Run run = run(tenantId, institutionId, runId);
        authorise(principal, institutionId, "PAYROLL_VERIFY");
        if (!List.of("LOCKED", "PAID").contains(run.status())) {
            throw new BusinessRuleViolationException("PAYROLL_UNLOCK_NOT_REQUIRED",
                    "Only a locked or paid payroll month needs an unlock request.");
        }
        if (request == null || request.reason() == null || request.reason().trim().length() < 5
                || request.reason().trim().length() > 500) {
            throw new IllegalArgumentException("Write a reason of 5 to 500 characters so the unlock can be reviewed.");
        }
        Integer openRequests=jdbc.queryForObject("""
                SELECT count(*) FROM app.payroll_unlock_request
                 WHERE tenant_id=? AND payroll_run_id=? AND status IN ('PENDING','APPROVED')
                """,Integer.class,tenantId,runId);
        if(openRequests!=null && openRequests>0) throw new BusinessRuleViolationException(
                "PAYROLL_UNLOCK_ALREADY_PENDING",
                "An unlock request is already awaiting a decision for this month. Check the Approvals inbox.");
        String activeRole = activeRole();
        java.util.List<String> standaloneRoles = standaloneRoles(tenantId, institutionId, activeRole);
        String approverRole = standaloneRoles != null ? standaloneRoles.get(0)
                : approverRole(tenantId, institutionId, run.institutionType(), activeRole);
        UUID unlockId = UUID.randomUUID(), approvalId = UUID.randomUUID();
        java.time.OffsetDateTime now = com.edu360.api.time.SqlTime.nowUtc();
        jdbc.update("""
                INSERT INTO app.approval_request
                  (tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,
                   requested_by_user_id,requester_active_role,status,current_step_no,created_at,created_by,
                   updated_at,updated_by,row_version)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,1)
                """, tenantId, approvalId, institutionId,
                "PAYROLL_UNLOCK_" + (isSchool(run.institutionType()) ? "SCHOOL" : "COLLEGE"),
                "PAYROLL_UNLOCK_REQUEST", unlockId, principal.userAccountId(), activeRole, "PENDING", 1,
                now, principal.userAccountId(), now, principal.userAccountId());
        jdbc.update("""
                INSERT INTO app.payroll_unlock_request
                  (tenant_id,payroll_unlock_request_id,payroll_run_id,institution_id,reason,status,
                   requested_by,approval_request_id)
                VALUES (?,?,?,?,?,'PENDING',?,?)
                """, tenantId, unlockId, runId, institutionId, request.reason().trim(),
                principal.userAccountId(), approvalId);
        if (standaloneRoles != null) {
            insertStandaloneSteps(tenantId, approvalId, standaloneRoles, principal.userAccountId(), now);
        } else {
            jdbc.update("""
                INSERT INTO app.approval_step
                  (tenant_id,approval_step_id,approval_request_id,step_no,approver_role_code,decision,
                   created_at,created_by,updated_at,updated_by,row_version)
                VALUES (?,?,?,?,?,?,?,?,?,?,1)
                """, tenantId, UUID.randomUUID(), approvalId, 1, approverRole, "PENDING",
                now, principal.userAccountId(), now, principal.userAccountId());
        }
        if (approvalCounts != null) approvalCounts.publishForRole(tenantId, institutionId, approverRole);
        audit.record(AuditEventType.APPROVAL, null, principal.userAccountId().toString(), null,
                "Payroll unlock request submitted for independent approval.");
        return new WorkflowResult(runId, "UNLOCK_PENDING", standaloneRoles != null
                ? "The unlock request was sent for approval to " + com.edu360.api.approval.StandaloneSchoolApprovals.chainWords(standaloneRoles)
                        + ". The month remains locked until approval."
                : "The unlock request is waiting for a different authorised approver. The month remains locked until approval.");
    }

    private void appendLedger(UUID tenantId, UUID institutionId, UUID runId, LedgerLine line,
            String kind, BigDecimal amount, UUID actor, String reference) {
        jdbc.update("""
                INSERT INTO app.payroll_ledger_entry
                  (tenant_id,payroll_ledger_entry_id,payroll_run_id,payroll_line_id,institution_id,
                   staff_profile_id,entry_kind,amount,entry_reference,recorded_by)
                VALUES (?,?,?,?,?,?,?,?,?,?)
                """, tenantId, UUID.randomUUID(), runId, line.lineId(), institutionId,
                line.staffId(), kind, amount, reference + ":" + kind, actor);
    }

    private Run run(UUID tenantId, UUID institutionId, UUID runId) {
        Run run = jdbc.query("""
                SELECT r.payroll_run_id,r.institution_id,r.created_by,r.status,i.institution_type
                  FROM app.payroll_run r JOIN app.institution i
                    ON i.tenant_id=r.tenant_id AND i.institution_id=r.institution_id
                 WHERE r.tenant_id=? AND r.institution_id=? AND r.payroll_run_id=? FOR UPDATE
                """, rs -> rs.next() ? new Run(rs.getObject("payroll_run_id", UUID.class),
                    rs.getObject("institution_id", UUID.class), rs.getObject("created_by", UUID.class),
                    rs.getString("status"), rs.getString("institution_type")) : null,
                tenantId, institutionId, runId);
        if (run == null) throw new BusinessRuleViolationException("PAYROLL_RUN_NOT_FOUND",
                "This payroll run could not be found in the selected institution. Refresh the page or contact your Admin.");
        return run;
    }

    private void authorise(TenantPrincipal principal, UUID institutionId, String action) {
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        access.authorize(caller, institutionId, "STAFF_RECORD_MANAGE", action, RbacTarget.NONE);
    }

    private String activeRole() {
        String role = TenantContext.currentActiveRoleCode();
        if (role == null || role.isBlank()) throw new UnauthorizedException(
                "Choose your active institution role before submitting a payroll decision.");
        return role;
    }

    private String approverRole(UUID tenantId, UUID institutionId, String type, String requesterRole) {
        String primary = isSchool(type) ? "SCHOOL_PRINCIPAL"
                : ("UNIVERSITY".equalsIgnoreCase(type) ? "FINANCE_DIRECTOR" : "PRINCIPAL_COLLEGE");
        if (primary.equalsIgnoreCase(requesterRole)) {
            primary = "UNIVERSITY".equalsIgnoreCase(type) ? "MANAGEMENT" : "FINANCE_DIRECTOR";
        }
        if (primary.equalsIgnoreCase(requesterRole)) {
            throw new BusinessRuleViolationException("SECOND_PAYROLL_APPROVER_REQUIRED",
                    "A different authorised approver is required for this payroll. Ask Management or the Finance Director to review it.");
        }
        return primary;
    }

    private static boolean isSchool(String type) { return "SCHOOL".equalsIgnoreCase(type); }

    private record Run(UUID id, UUID institutionId, UUID createdBy, String status, String institutionType) {}
    private record LedgerLine(UUID lineId, UUID staffId, BigDecimal gross, BigDecimal deductions,
            BigDecimal lossOfPay, BigDecimal net) {}

    public record WorkflowResult(UUID payrollRunId, String status, String message) {}
    public record PaymentRequest(String paymentReference, LocalDate paymentDate) {}
    public record UnlockRequest(String reason) {}
}
