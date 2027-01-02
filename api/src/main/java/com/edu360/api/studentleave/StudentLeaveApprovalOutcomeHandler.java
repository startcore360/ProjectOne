package com.edu360.api.studentleave;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;

/**
 * WHAT: the final effect of a student leave approval (processes STUDENT_LEAVE_COLLEGE / STUDENT_LEAVE_SCHOOL).
 *
 * HOW: approved - the leave becomes APPROVED and every ABSENT register entry of the student on those dates
 * becomes ON_APPROVED_LEAVE (app.fn_student_leave_apply_attendance; registers written later are marked by
 * trg_attendance_entry_student_leave). Rejected - REJECTED; the reason stays on the approval step.
 * Cancelled through the shared "my requests" screen - CANCELLED.
 *
 * WHY attendance is only relabelled: decision 25 Dec 2026, approved leave still counts as absent for the
 * 75% rule. app.v_attendance_percentage counts only PRESENT as attended, so nothing else changes.
 */
@Component
public class StudentLeaveApprovalOutcomeHandler implements ApprovalOutcomeHandler {

    private final JdbcTemplate jdbc;

    public StudentLeaveApprovalOutcomeHandler(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean supports(ApprovalRequest request) {
        return request != null && "LEAVE_REQUEST".equalsIgnoreCase(request.getSubjectType())
                && StudentLeaveChain.isStudentLeaveProcess(request.getProcessCode());
    }

    @Override
    @Transactional
    public void apply(UUID tenantId, ApprovalRequest approval, boolean approved, UUID actorId) {
        List<String> status = jdbc.query("""
                SELECT status FROM app.leave_request WHERE tenant_id=? AND leave_request_id=? FOR UPDATE
                """, (rs, n) -> rs.getString(1), tenantId, approval.getSubjectId());
        if (status.isEmpty()) {
            throw new BusinessRuleViolationException("LEAVE_REQUEST_MISSING",
                    "The leave request linked to this approval no longer exists.");
        }
        if (!"PENDING".equals(status.get(0))) {
            throw new BusinessRuleViolationException("LEAVE_REQUEST_NOT_PENDING", "This leave request is no longer pending.");
        }
        if ("CANCELLED".equals(approval.getStatus())) {
            jdbc.update("""
                    UPDATE app.leave_request SET status='CANCELLED',cancelled_at=now(),cancelled_by=?,updated_by=?
                     WHERE tenant_id=? AND leave_request_id=?
                    """, actorId, actorId, tenantId, approval.getSubjectId());
            return;
        }
        jdbc.update("UPDATE app.leave_request SET status=?,updated_by=? WHERE tenant_id=? AND leave_request_id=?",
                approved ? "APPROVED" : "REJECTED", actorId, tenantId, approval.getSubjectId());
        if (approved) {
            jdbc.queryForObject("SELECT app.fn_student_leave_apply_attendance(?,?,?)", Integer.class,
                    tenantId, approval.getSubjectId(), actorId);
        }
    }
}
