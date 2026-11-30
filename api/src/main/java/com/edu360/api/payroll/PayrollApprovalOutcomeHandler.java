package com.edu360.api.payroll;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;

/** Applies payroll run and unlock decisions from the existing shared approval inbox. */
@Component
public class PayrollApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;

    public PayrollApprovalOutcomeHandler(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public boolean supports(ApprovalRequest request) {
        if (request == null) return false;
        String type = request.getSubjectType() == null ? "" : request.getSubjectType();
        String process = request.getProcessCode() == null ? "" : request.getProcessCode();
        return ("PAYROLL_RUN".equalsIgnoreCase(type)
                    && ("PAYROLL_RUN_SCHOOL".equalsIgnoreCase(process)
                        || "PAYROLL_RUN_COLLEGE".equalsIgnoreCase(process)))
                || ("PAYROLL_UNLOCK_REQUEST".equalsIgnoreCase(type)
                    && ("PAYROLL_UNLOCK_SCHOOL".equalsIgnoreCase(process)
                        || "PAYROLL_UNLOCK_COLLEGE".equalsIgnoreCase(process)));
    }

    @Override
    @Transactional
    public void apply(UUID tenantId, ApprovalRequest approval, boolean approved, UUID actorUserId) {
        if ("PAYROLL_RUN".equalsIgnoreCase(approval.getSubjectType())) {
            decideRun(tenantId, approval, approved, actorUserId);
        } else {
            decideUnlock(tenantId, approval, approved, actorUserId);
        }
    }

    private void decideRun(UUID tenantId, ApprovalRequest approval, boolean approved, UUID actor) {
        Run run = jdbc.query("""
            SELECT payroll_run_id,institution_id,created_by,status
              FROM app.payroll_run WHERE tenant_id=? AND payroll_run_id=? FOR UPDATE
            """, rs -> rs.next() ? new Run(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),
                rs.getObject(3,UUID.class),rs.getString(4)) : null, tenantId, approval.getSubjectId());
        if (run == null || !run.institutionId().equals(approval.getInstitutionId())
                || !approval.getId().getApprovalRequestId().equals(
                    jdbc.queryForObject("SELECT approval_request_id FROM app.payroll_run WHERE tenant_id=? AND payroll_run_id=?",
                        UUID.class,tenantId,approval.getSubjectId()))) {
            throw new BusinessRuleViolationException("PAYROLL_APPROVAL_SCOPE_MISMATCH",
                    "The approval request does not match this payroll month and institution.");
        }
        if (run.createdBy().equals(actor) || approval.getRequestedByUserId().equals(actor)) {
            throw new BusinessRuleViolationException("PAYROLL_SELF_APPROVAL",
                    "A different authorised approver must decide this payroll.");
        }
        Integer ownPayee = jdbc.queryForObject("""
            SELECT count(*) FROM app.payroll_line l JOIN app.staff_profile s
              ON s.tenant_id=l.tenant_id AND s.staff_profile_id=l.staff_profile_id
             WHERE l.tenant_id=? AND l.payroll_run_id=? AND s.user_account_id=?
            """,Integer.class,tenantId,run.id(),actor);
        if (ownPayee != null && ownPayee > 0) {
            throw new BusinessRuleViolationException("PAYROLL_OWN_SALARY_APPROVAL",
                    "An approver cannot approve a payroll month that includes their own pay. Ask a second authorised approver.");
        }
        if (!"SUBMITTED".equals(run.status())) {
            throw new BusinessRuleViolationException("PAYROLL_NOT_SUBMITTED",
                    "This payroll is no longer awaiting approval. Refresh the page or contact your Admin.");
        }
        String decision=approved?"APPROVED":"REJECTED";
        jdbc.update("""
            INSERT INTO app.payroll_run_decision
              (tenant_id,payroll_run_decision_id,institution_id,payroll_run_id,approval_request_id,
               decision,decision_note,decided_by)
            VALUES (?,?,?,?,?,?,?,?)
            """,tenantId,UUID.randomUUID(),run.institutionId(),run.id(),
                approval.getId().getApprovalRequestId(),decision,
                approved?"Approved through the shared approval inbox.":"Rejected through the shared approval inbox.",actor);
        jdbc.update("""
            UPDATE app.payroll_run SET status=?,approved_at=?,approved_by=?,row_version=row_version+1
             WHERE tenant_id=? AND payroll_run_id=? AND status='SUBMITTED'
            """,approved?"APPROVED":"DRAFT",approved?java.time.Instant.now():null,
                approved?actor:null,tenantId,run.id());
    }

    private void decideUnlock(UUID tenantId, ApprovalRequest approval, boolean approved, UUID actor) {
        Unlock unlock=jdbc.query("""
            SELECT payroll_unlock_request_id,payroll_run_id,institution_id,requested_by,approval_request_id
              FROM app.payroll_unlock_request
             WHERE tenant_id=? AND payroll_unlock_request_id=? FOR UPDATE
            """,rs->rs.next()?new Unlock(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),
                rs.getObject(3,UUID.class),rs.getObject(4,UUID.class),rs.getObject(5,UUID.class)):null,
            tenantId,approval.getSubjectId());
        if(unlock==null || !unlock.institutionId().equals(approval.getInstitutionId())
                || !unlock.approvalId().equals(approval.getId().getApprovalRequestId())) {
            throw new BusinessRuleViolationException("PAYROLL_UNLOCK_SCOPE_MISMATCH",
                    "The unlock decision does not match this payroll month and institution.");
        }
        if(unlock.requestedBy().equals(actor) || approval.getRequestedByUserId().equals(actor)) {
            throw new BusinessRuleViolationException("PAYROLL_UNLOCK_SELF_APPROVAL",
                    "A different authorised approver must decide this unlock request.");
        }
        String decision=approved?"APPROVED":"REJECTED";
        int changed=jdbc.update("""
            UPDATE app.payroll_unlock_request
               SET status=?,decided_at=now(),decided_by=?,decision_note=?
             WHERE tenant_id=? AND payroll_unlock_request_id=? AND status='PENDING'
            """,decision,actor,
                approved?"Approved through the shared approval inbox.":"Rejected through the shared approval inbox.",
                tenantId,unlock.id());
        if(changed!=1) throw new BusinessRuleViolationException("PAYROLL_UNLOCK_ALREADY_DECIDED",
                "This unlock request has already been decided. Refresh the page to see its current status.");
        if(approved) {
            int runChanged=jdbc.update("""
                UPDATE app.payroll_run SET status='DRAFT',row_version=row_version+1
                 WHERE tenant_id=? AND payroll_run_id=? AND institution_id=? AND status IN ('LOCKED','PAID')
                """,tenantId,unlock.runId(),unlock.institutionId());
            if(runChanged!=1) throw new BusinessRuleViolationException("PAYROLL_UNLOCK_RUN_CHANGED",
                    "The payroll month could not be reopened. Contact your Admin before making changes.");
        }
    }

    private record Run(UUID id,UUID institutionId,UUID createdBy,String status) {}
    private record Unlock(UUID id,UUID runId,UUID institutionId,UUID requestedBy,UUID approvalId) {}
}
