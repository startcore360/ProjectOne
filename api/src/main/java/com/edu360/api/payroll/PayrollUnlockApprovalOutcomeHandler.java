package com.edu360.api.payroll;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;

/** Resolves unlock requests through the existing approval inbox; successful unlocks are single-use. */
@Component
public class PayrollUnlockApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;

    public PayrollUnlockApprovalOutcomeHandler(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public boolean supports(ApprovalRequest request) {
        return request != null && "PAYROLL_UNLOCK_REQUEST".equalsIgnoreCase(request.getSubjectType())
                && request.getProcessCode() != null
                && request.getProcessCode().toUpperCase(java.util.Locale.ROOT).startsWith("PAYROLL_UNLOCK_");
    }

    @Override
    @Transactional
    public void apply(UUID tenantId, ApprovalRequest approval, boolean approved, UUID actorUserId) {
        Unlock unlock = jdbc.query("""
                SELECT payroll_unlock_request_id,payroll_run_id,institution_id,requested_by,approval_request_id,status
                  FROM app.payroll_unlock_request
                 WHERE tenant_id=? AND payroll_unlock_request_id=? FOR UPDATE
                """, rs -> rs.next() ? new Unlock(rs.getObject("payroll_unlock_request_id", UUID.class),
                    rs.getObject("payroll_run_id", UUID.class), rs.getObject("institution_id", UUID.class),
                    rs.getObject("requested_by", UUID.class), rs.getObject("approval_request_id", UUID.class),
                    rs.getString("status")) : null, tenantId, approval.getSubjectId());
        if (unlock == null || !approval.getInstitutionId().equals(unlock.institutionId())
                || !approval.getId().getApprovalRequestId().equals(unlock.approvalRequestId())) {
            throw new BusinessRuleViolationException("PAYROLL_UNLOCK_SCOPE_MISMATCH",
                    "The unlock approval does not match this payroll month. Contact your Admin.");
        }
        if (!"PENDING".equals(unlock.status())) {
            throw new BusinessRuleViolationException("PAYROLL_UNLOCK_ALREADY_DECIDED",
                    "This unlock request already has a decision. Refresh the page to see its status.");
        }
        if (actorUserId.equals(unlock.requestedBy())) {
            throw new BusinessRuleViolationException("PAYROLL_UNLOCK_SELF_APPROVAL",
                    "You cannot approve your own unlock request. Ask another authorised approver.");
        }
        Integer ownPayee = jdbc.queryForObject("""
                SELECT count(*) FROM app.payroll_line l
                  JOIN app.staff_profile s ON s.tenant_id=l.tenant_id
                   AND s.staff_profile_id=l.staff_profile_id
                 WHERE l.tenant_id=? AND l.payroll_run_id=? AND s.user_account_id=?
                """, Integer.class, tenantId, unlock.runId(), actorUserId);
        if (ownPayee != null && ownPayee > 0) {
            throw new BusinessRuleViolationException("PAYROLL_UNLOCK_OWN_SALARY_APPROVAL",
                    "You cannot approve an unlock for a month that includes your own pay. Ask a second authorised approver.");
        }
        jdbc.update("""
                UPDATE app.payroll_unlock_request
                   SET status=?,decided_at=now(),decided_by=?,decision_note=?
                 WHERE tenant_id=? AND payroll_unlock_request_id=? AND status='PENDING'
                """, approved ? "APPROVED" : "REJECTED", actorUserId,
                approved ? "Approved through the shared approval inbox." : "Rejected through the shared approval inbox.",
                tenantId, unlock.id());
        if (approved) {
            jdbc.update("""
                    UPDATE app.payroll_run
                       SET status='DRAFT',row_version=row_version+1
                     WHERE tenant_id=? AND payroll_run_id=? AND status IN ('LOCKED','PAID')
                    """, tenantId, unlock.runId());
        }
    }

    private record Unlock(UUID id, UUID runId, UUID institutionId, UUID requestedBy,
            UUID approvalRequestId, String status) {}
}
