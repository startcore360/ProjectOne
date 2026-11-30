package com.edu360.api.payroll;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;

/** Makes an immutable salary revision effective only after its shared-inbox decision. */
@Component
public class SalaryAssignmentOutcomeHandler implements ApprovalOutcomeHandler {
    public static final String SUBJECT_TYPE = "STAFF_SALARY_ASSIGNMENT";
    public static final String PROCESS_SCHOOL = "STAFF_SALARY_CHANGE_SCHOOL";
    public static final String PROCESS_COLLEGE = "STAFF_SALARY_CHANGE_COLLEGE";
    private final JdbcTemplate jdbc;

    public SalaryAssignmentOutcomeHandler(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public boolean supports(ApprovalRequest request) {
        return request != null && SUBJECT_TYPE.equalsIgnoreCase(request.getSubjectType())
                && (PROCESS_SCHOOL.equalsIgnoreCase(request.getProcessCode())
                    || PROCESS_COLLEGE.equalsIgnoreCase(request.getProcessCode()));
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
        if (revision == null || approval.getInstitutionId() == null
                || !approval.getInstitutionId().equals(revision.institutionId())
                || !approval.getId().getApprovalRequestId().equals(revision.approvalRequestId())) {
            throw new BusinessRuleViolationException("SALARY_REVISION_APPROVAL_SCOPE_MISMATCH",
                    "The salary change approval does not match this staff member and institution.");
        }
        if (revision.createdBy().equals(actorUserId) || approval.getRequestedByUserId().equals(actorUserId)) {
            throw new BusinessRuleViolationException("SALARY_CHANGE_SELF_APPROVAL_FORBIDDEN",
                    "You cannot approve a salary change that you requested. Ask another authorised Admin.");
        }
        String decision = approved ? "APPROVED" : "REJECTED";
        jdbc.update("""
            INSERT INTO app.staff_salary_assignment_decision
              (tenant_id,salary_assignment_decision_id,institution_id,staff_salary_assignment_id,
               approval_request_id,decision,decision_note,decided_by)
            VALUES (?,?,?,?,?,?,?,?)
            """, tenantId, UUID.randomUUID(), revision.institutionId(), revision.id(),
                revision.approvalRequestId(), decision,
                approved ? "Approved through the shared approval inbox." : "Rejected through the shared approval inbox.",
                actorUserId);
    }

    private record SalaryRevision(UUID id, UUID institutionId, UUID approvalRequestId, UUID createdBy) {}
}
