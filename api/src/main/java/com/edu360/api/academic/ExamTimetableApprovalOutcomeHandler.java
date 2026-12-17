package com.edu360.api.academic;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;

/**
 * WHAT: the final effect of an exam timetable approval (standalone school, decision TPA-16).
 * Approved: the cycle becomes SCHEDULED. Rejected or cancelled: it returns to DRAFT so it can be corrected and sent again.
 */
@Component
public class ExamTimetableApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;

    public ExamTimetableApprovalOutcomeHandler(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public boolean supports(ApprovalRequest request) {
        return "EXAM_TIMETABLE".equalsIgnoreCase(request.getProcessCode())
                && "EXAM_CYCLE".equalsIgnoreCase(request.getSubjectType());
    }

    @Override
    @Transactional
    public void apply(UUID tenantId, ApprovalRequest request, boolean approved, UUID actorUserId) {
        int changed = jdbc.update("""
                UPDATE app.exam_cycle
                   SET status = ?, approval_request_id = CASE WHEN ? THEN approval_request_id ELSE NULL END, updated_by = ?
                 WHERE tenant_id = ? AND exam_cycle_id = ? AND status = 'PENDING_APPROVAL'
                """, approved ? "SCHEDULED" : "DRAFT", approved, actorUserId, tenantId, request.getSubjectId());
        if (changed != 1) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_NOT_PENDING",
                    "The exam timetable is missing or is no longer waiting for approval.");
        }
    }
}
