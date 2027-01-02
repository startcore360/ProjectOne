package com.edu360.api.academic;

import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * WHAT: the final effect of a college marks approval (MARKS_COLLEGE and MARKS_EXTERNAL, UD-47). Approved: the section's
 * marks become APPROVED, which the publish gate (migration 155) reads. Sent back: they become REJECTED with the reason.
 * Cancelled: the submission closes and the marks stay as they were.
 *
 * WHY only ENTERED and REJECTED marks change: a mark an outside examiner approved the old way is already final.
 */
@Component
public class CollegeMarksApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;

    public CollegeMarksApprovalOutcomeHandler(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public boolean supports(ApprovalRequest request) {
        return ApprovalInboxService.isCollegeMarks(request)
                && SchoolMarksSubmissionService.SUBJECT_TYPE.equalsIgnoreCase(request.getSubjectType());
    }

    @Override
    @Transactional
    public void apply(UUID tenantId, ApprovalRequest request, boolean approved, UUID actorUserId) {
        UUID submissionId = request.getSubjectId();
        boolean cancelled = "CANCELLED".equalsIgnoreCase(request.getStatus());
        String reason = approved || cancelled ? null
                : SchoolMarksApprovalOutcomeHandler.rejectionRemark(jdbc, tenantId, request);
        String status = approved ? "APPROVED" : cancelled ? "CANCELLED" : "REJECTED";
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT ps.exam_schedule_id, ps.section_id, ps.status, ec.academic_session_id
                  FROM app.exam_paper_submission ps
                  JOIN app.exam_schedule es ON es.tenant_id = ps.tenant_id AND es.exam_schedule_id = ps.exam_schedule_id
                  JOIN app.exam_cycle ec ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
                 WHERE ps.tenant_id = ? AND ps.exam_paper_submission_id = ?
                """, tenantId, submissionId);
        int closed = rows.isEmpty() ? 0 : jdbc.update("""
                UPDATE app.exam_paper_submission
                   SET status = ?, decision_remark = ?, decided_by_user_id = ?, decided_at = now(), updated_by = ?,
                       row_version = row_version + 1
                 WHERE tenant_id = ? AND exam_paper_submission_id = ? AND status = 'SUBMITTED'
                """, status, reason, cancelled ? null : actorUserId, actorUserId, tenantId, submissionId);
        if (closed != 1) {
            throw new BusinessRuleViolationException("MARKS_SUBMISSION_NOT_PENDING",
                    "These marks are no longer waiting for approval. Refresh to see their current status.");
        }
        if (cancelled) return;
        Map<String, Object> row = rows.get(0);
        jdbc.update("""
                UPDATE app.exam_mark
                   SET status = ?, external_examiner_comment = COALESCE(?::text, external_examiner_comment), updated_at = now(),
                       updated_by = ?, row_version = row_version + 1
                 WHERE tenant_id = ? AND exam_schedule_id = ? AND status IN ('ENTERED','REJECTED')
                   AND student_profile_id IN (SELECT e.student_profile_id FROM app.student_enrollment e
                                               WHERE e.tenant_id = ? AND e.section_id = ? AND e.academic_session_id = ?)
                """, status, reason, actorUserId, tenantId, row.get("exam_schedule_id"), tenantId, row.get("section_id"),
                row.get("academic_session_id"));
    }
}
