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
 * WHAT: the final effect of a school marks approval (MARKS_SCHOOL, migration 156).
 * Approved: every mark of that paper for the section's students becomes APPROVED, which is what the exam-cycle
 * publish gate (migration 155) and the report-card gate read. Sent back: they become REJECTED with the approver's
 * reason, so the teacher sees them under "Sent back to you", corrects them and submits again.
 * Cancelled by the teacher: the submission closes and the marks stay as they were.
 */
@Component
public class SchoolMarksApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;

    public SchoolMarksApprovalOutcomeHandler(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public boolean supports(ApprovalRequest request) {
        return ApprovalInboxService.SCHOOL_MARKS_PROCESS.equalsIgnoreCase(request.getProcessCode())
                && SchoolMarksSubmissionService.SUBJECT_TYPE.equalsIgnoreCase(request.getSubjectType());
    }

    @Override
    @Transactional
    public void apply(UUID tenantId, ApprovalRequest request, boolean approved, UUID actorUserId) {
        UUID submissionId = request.getSubjectId();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT ps.exam_schedule_id, ps.section_id, ps.status, ec.academic_session_id
                  FROM app.exam_paper_submission ps
                  JOIN app.exam_schedule es ON es.tenant_id = ps.tenant_id AND es.exam_schedule_id = ps.exam_schedule_id
                  JOIN app.exam_cycle ec ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
                 WHERE ps.tenant_id = ? AND ps.exam_paper_submission_id = ?
                """, tenantId, submissionId);
        if (rows.isEmpty() || !"SUBMITTED".equals(rows.get(0).get("status"))) {
            throw new BusinessRuleViolationException("MARKS_SUBMISSION_NOT_PENDING",
                    "These marks are no longer waiting for approval. Refresh to see their current status.");
        }
        Map<String, Object> row = rows.get(0);
        boolean cancelled = "CANCELLED".equalsIgnoreCase(request.getStatus());
        String reason = approved || cancelled ? null : rejectionRemark(jdbc, tenantId, request);
        String status = approved ? "APPROVED" : cancelled ? "CANCELLED" : "REJECTED";

        jdbc.update("""
                UPDATE app.exam_paper_submission
                   SET status = ?, decision_remark = ?, decided_by_user_id = ?, decided_at = now(), updated_by = ?,
                       row_version = row_version + 1
                 WHERE tenant_id = ? AND exam_paper_submission_id = ? AND status = 'SUBMITTED'
                """, status, reason, cancelled ? null : actorUserId, actorUserId, tenantId, submissionId);
        if (cancelled) return;

        // The marks of this paper for students of this section in the paper's academic year.
        String studentsOfSection = """
                SELECT e.student_profile_id FROM app.student_enrollment e
                 WHERE e.tenant_id = ? AND e.section_id = ? AND e.academic_session_id = ?
                """;
        if (approved) {
            jdbc.update("""
                    UPDATE app.exam_mark SET status = 'APPROVED', updated_at = now(), updated_by = ?, row_version = row_version + 1
                     WHERE tenant_id = ? AND exam_schedule_id = ? AND status <> 'APPROVED'
                       AND student_profile_id IN (""" + studentsOfSection + ")",
                    actorUserId, tenantId, row.get("exam_schedule_id"), tenantId, row.get("section_id"),
                    row.get("academic_session_id"));
        } else {
            jdbc.update("""
                    UPDATE app.exam_mark SET status = 'REJECTED', external_examiner_comment = ?, updated_at = now(),
                           updated_by = ?, row_version = row_version + 1
                     WHERE tenant_id = ? AND exam_schedule_id = ?
                       AND student_profile_id IN (""" + studentsOfSection + ")",
                    reason, actorUserId, tenantId, row.get("exam_schedule_id"), tenantId, row.get("section_id"),
                    row.get("academic_session_id"));
        }
    }

    /** The reason recorded on the step that sent the paper back (a rejection always carries one). */
    static String rejectionRemark(JdbcTemplate jdbc, UUID tenantId, ApprovalRequest request) {
        List<String> remarks = jdbc.query("""
                SELECT remark FROM app.approval_step
                 WHERE tenant_id = ? AND approval_request_id = ? AND decision = 'REJECTED'
                 ORDER BY step_no DESC LIMIT 1
                """, (rs, i) -> rs.getString(1), tenantId, request.getId().getApprovalRequestId());
        String remark = remarks.isEmpty() ? null : remarks.get(0);
        return remark == null || remark.isBlank() ? "Sent back without a reason." : remark.trim();
    }
}
