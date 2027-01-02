package com.edu360.api.payroll;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;

/** Records final salary revision decisions as append-only outcomes; the revision itself is never edited. */
@Component
public class SalaryAssignmentApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;

    public SalaryAssignmentApprovalOutcomeHandler(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean supports(ApprovalRequest request) {
        return request != null && "SALARY_CHANGE_REQUEST".equalsIgnoreCase(request.getSubjectType())
                && ("SALARY_CHANGE_SCHOOL".equalsIgnoreCase(request.getProcessCode())
                    || "SALARY_CHANGE_COLLEGE".equalsIgnoreCase(request.getProcessCode()));
    }

    @Override
    @Transactional
    public void apply(UUID tenantId, ApprovalRequest approval, boolean approved, UUID actorUserId) {
        SalaryRevision revision = jdbc.query("""
                SELECT staff_salary_assignment_id,institution_id,approval_request_id,created_by
                  FROM app.staff_salary_assignment
                 WHERE tenant_id=? AND staff_salary_assignment_id=? FOR UPDATE
                """, rs -> rs.next() ? new SalaryRevision(
                    rs.getObject("staff_salary_assignment_id", UUID.class),
                    rs.getObject("institution_id", UUID.class),
                    rs.getObject("approval_request_id", UUID.class),
                    rs.getObject("created_by", UUID.class)) : null,
                tenantId, approval.getSubjectId());
        if (revision == null) {
            throw new BusinessRuleViolationException("SALARY_REVISION_NOT_FOUND",
                    "The salary change is no longer available. Refresh the page or contact your Admin.");
        }
        if (!approval.getId().getApprovalRequestId().equals(revision.approvalRequestId())
                || !approval.getInstitutionId().equals(revision.institutionId())) {
            throw new BusinessRuleViolationException("SALARY_APPROVAL_SCOPE_MISMATCH",
                    "The approval does not match this institution's salary change. Contact your Admin.");
        }
        if (revision.createdBy() != null && revision.createdBy().equals(actorUserId)) {
            throw new BusinessRuleViolationException("SALARY_CHANGE_SELF_APPROVAL_FORBIDDEN",
                    "You cannot approve a salary change that you requested. Ask another authorised approver.");
        }
        Integer existing = jdbc.queryForObject("""
                SELECT count(*) FROM app.staff_salary_assignment_decision
                 WHERE tenant_id=? AND staff_salary_assignment_id=?
                """, Integer.class, tenantId, revision.id());
        if (existing != null && existing > 0) {
            throw new BusinessRuleViolationException("SALARY_CHANGE_ALREADY_DECIDED",
                    "This salary change already has a final decision. Refresh the page to see its status.");
        }
        jdbc.update("""
                INSERT INTO app.staff_salary_assignment_decision
                  (tenant_id,salary_assignment_decision_id,institution_id,staff_salary_assignment_id,
                   approval_request_id,decision,decision_note,decided_by)
                VALUES (?,?,?,?,?,?,?,?)
                """, tenantId, UUID.randomUUID(), revision.institutionId(), revision.id(),
                revision.approvalRequestId(), approved ? "APPROVED" : "REJECTED",
                approved ? "Approved through the shared approval inbox."
                        : "Rejected through the shared approval inbox.", actorUserId);
    }

    private record SalaryRevision(UUID id, UUID institutionId, UUID approvalRequestId, UUID createdBy) {}
}
