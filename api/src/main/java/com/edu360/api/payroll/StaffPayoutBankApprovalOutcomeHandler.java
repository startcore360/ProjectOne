package com.edu360.api.payroll;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;

/** Appends the shared-inbox decision for a staff payout account revision. */
@Component
public class StaffPayoutBankApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;
    public StaffPayoutBankApprovalOutcomeHandler(JdbcTemplate jdbc) { this.jdbc=jdbc; }

    @Override
    public boolean supports(ApprovalRequest request) {
        return request!=null && "STAFF_BANK_ACCOUNT_CHANGE".equalsIgnoreCase(request.getSubjectType())
                && "STAFF_BANK_CHANGE".equalsIgnoreCase(request.getProcessCode());
    }

    @Override
    @Transactional
    public void apply(UUID tenantId,ApprovalRequest approval,boolean approved,UUID actorUserId) {
        // The request row is append-only and the application may not lock it (FOR UPDATE needs the UPDATE right), so two
        // decisions at the same moment wait on this lock instead. The unique decision per request is the last guard.
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))::text", "STAFF_BANK_CHANGE:"+tenantId+":"+approval.getSubjectId());
        BankRevision revision=jdbc.query("""
                SELECT staff_payout_bank_revision_id,institution_id,approval_request_id,created_by
                  FROM app.staff_payout_bank_revision
                 WHERE tenant_id=? AND staff_payout_bank_revision_id=?
                """,rs->rs.next()?new BankRevision(rs.getObject("staff_payout_bank_revision_id",UUID.class),
                    rs.getObject("institution_id",UUID.class),rs.getObject("approval_request_id",UUID.class),
                    rs.getObject("created_by",UUID.class)):null,tenantId,approval.getSubjectId());
        if(revision==null) throw new BusinessRuleViolationException("BANK_REVISION_NOT_FOUND",
                "The bank account change is no longer available. Refresh the page or contact your institution Admin.");
        if(!approval.getId().getApprovalRequestId().equals(revision.approvalRequestId())
                || !approval.getInstitutionId().equals(revision.institutionId()))
            throw new BusinessRuleViolationException("BANK_APPROVAL_SCOPE_MISMATCH",
                    "This approval does not match the selected institution's bank account change.");
        if(revision.createdBy().equals(actorUserId))
            throw new BusinessRuleViolationException("BANK_CHANGE_SELF_APPROVAL_FORBIDDEN",
                    "You cannot approve your own bank account change. Ask another authorised institution approver.");
        Integer existing=jdbc.queryForObject("""
                SELECT count(*) FROM app.staff_payout_bank_decision
                 WHERE tenant_id=? AND staff_payout_bank_revision_id=?
                """,Integer.class,tenantId,revision.id());
        if(existing!=null && existing>0) throw new BusinessRuleViolationException(
                "BANK_CHANGE_ALREADY_DECIDED","This bank account change already has a final decision. Refresh to see its status.");
        jdbc.update("""
                INSERT INTO app.staff_payout_bank_decision
                  (tenant_id,staff_payout_bank_decision_id,institution_id,staff_payout_bank_revision_id,
                   approval_request_id,decision,decision_note,decided_by)
                VALUES (?,?,?,?,?,?,?,?)
                """,tenantId,UUID.randomUUID(),revision.institutionId(),revision.id(),
                revision.approvalRequestId(),approved?"APPROVED":"REJECTED",
                approved?"Approved through the shared approval inbox.":"Rejected through the shared approval inbox.",
                actorUserId);
    }
    private record BankRevision(UUID id,UUID institutionId,UUID approvalRequestId,UUID createdBy) {}
}
