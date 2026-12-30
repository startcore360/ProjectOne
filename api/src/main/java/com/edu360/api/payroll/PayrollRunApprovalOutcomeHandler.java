package com.edu360.api.payroll;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;

/** Applies final shared-inbox payroll decisions without editing the append-only decision journal. */
@Component
public class PayrollRunApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;

    public PayrollRunApprovalOutcomeHandler(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public boolean supports(ApprovalRequest request) {
        return request != null && "PAYROLL_RUN".equalsIgnoreCase(request.getSubjectType())
                && request.getProcessCode() != null
                && request.getProcessCode().toUpperCase(java.util.Locale.ROOT).startsWith("PAYROLL_RUN_");
    }

    @Override
    @Transactional
    public void apply(UUID tenantId, ApprovalRequest approval, boolean approved, UUID actorUserId) {
        Run run = jdbc.query("""
                SELECT payroll_run_id,institution_id,created_by,approval_request_id,status
                  FROM app.payroll_run WHERE tenant_id=? AND payroll_run_id=? FOR UPDATE
                """, rs -> rs.next() ? new Run(rs.getObject("payroll_run_id", UUID.class),
                    rs.getObject("institution_id", UUID.class), rs.getObject("created_by", UUID.class),
                    rs.getObject("approval_request_id", UUID.class), rs.getString("status")) : null,
                tenantId, approval.getSubjectId());
        if (run == null || !approval.getInstitutionId().equals(run.institutionId())
                || !approval.getId().getApprovalRequestId().equals(run.approvalRequestId())) {
            throw new BusinessRuleViolationException("PAYROLL_APPROVAL_SCOPE_MISMATCH",
                    "The approval does not match this institution's payroll run. Contact your Admin.");
        }
        if (!"SUBMITTED".equals(run.status())) {
            throw new BusinessRuleViolationException("PAYROLL_NOT_SUBMITTED",
                    "This payroll is no longer awaiting approval. Refresh the page to see its current status.");
        }
        if (actorUserId.equals(run.createdBy())) {
            throw new BusinessRuleViolationException("PAYROLL_SELF_APPROVAL",
                    "You cannot approve a payroll run that you prepared. Ask another authorised approver.");
        }
        Integer ownPayee = jdbc.queryForObject("""
                SELECT count(*) FROM app.payroll_line l
                  JOIN app.staff_profile s ON s.tenant_id=l.tenant_id
                   AND s.staff_profile_id=l.staff_profile_id
                 WHERE l.tenant_id=? AND l.payroll_run_id=? AND s.user_account_id=?
                """, Integer.class, tenantId, run.id(), actorUserId);
        if (ownPayee != null && ownPayee > 0) {
            throw new BusinessRuleViolationException("PAYROLL_OWN_SALARY_APPROVAL",
                    "You cannot approve a payroll month that includes your own pay. Ask a second authorised approver.");
        }
        if (approved) UnpaidLeaveGate.requireConfirmed(jdbc, tenantId, run.id(), "approve the payroll");
        jdbc.update("""
                INSERT INTO app.payroll_run_decision
                  (tenant_id,payroll_run_decision_id,institution_id,payroll_run_id,
                   approval_request_id,decision,decision_note,decided_by)
                VALUES (?,?,?,?,?,?,?,?)
                """, tenantId, UUID.randomUUID(), run.institutionId(), run.id(),
                run.approvalRequestId(), approved ? "APPROVED" : "REJECTED",
                approved ? "Approved through the shared approval inbox."
                        : "Rejected through the shared approval inbox.", actorUserId);
        if (approved) {
            jdbc.update("""
                    UPDATE app.payroll_run
                       SET status='APPROVED',approved_at=now(),approved_by=?,row_version=row_version+1
                     WHERE tenant_id=? AND payroll_run_id=? AND status='SUBMITTED'
                    """, actorUserId, tenantId, run.id());
        } else {
            jdbc.update("""
                    UPDATE app.payroll_run
                       SET status='DRAFT',approval_request_id=NULL,row_version=row_version+1
                     WHERE tenant_id=? AND payroll_run_id=? AND status='SUBMITTED'
                    """, tenantId, run.id());
        }
    }

    private record Run(UUID id, UUID institutionId, UUID createdBy, UUID approvalRequestId, String status) {}
}
