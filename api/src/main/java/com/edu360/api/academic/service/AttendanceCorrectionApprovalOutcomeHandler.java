package com.edu360.api.academic.service;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Activates the append-only attendance correction overlay after the shared approval inbox records approval. */
@Component
public class AttendanceCorrectionApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;

    public AttendanceCorrectionApprovalOutcomeHandler(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean supports(ApprovalRequest request) {
        return request != null && "ATTENDANCE_CORRECTION_REQUEST".equalsIgnoreCase(request.getSubjectType());
    }

    @Override
    @Transactional
    public void apply(UUID tenantId, ApprovalRequest approval, boolean approved, UUID actorUserId) {
        if (!supports(approval)) return;
        if (approved) {
            Integer stale = jdbc.queryForObject("""
                    SELECT count(*)
                      FROM app.attendance_correction c
                      JOIN app.attendance_entry e
                        ON e.tenant_id=c.tenant_id AND e.institution_id=c.institution_id
                       AND e.attendance_entry_id=c.attendance_entry_id AND e.academic_year=c.academic_year
                      LEFT JOIN LATERAL (
                        SELECT c2.new_status FROM app.attendance_correction c2
                        JOIN app.attendance_correction_request r2 ON r2.tenant_id=c2.tenant_id
                         AND r2.attendance_correction_request_id=c2.attendance_correction_request_id
                        WHERE c2.tenant_id=e.tenant_id AND c2.institution_id=e.institution_id
                          AND c2.attendance_entry_id=e.attendance_entry_id AND c2.academic_year=e.academic_year
                          AND r2.status='APPROVED' AND r2.applied_at IS NOT NULL
                        ORDER BY r2.applied_at DESC,c2.created_at DESC LIMIT 1
                      ) latest ON true
                     WHERE c.tenant_id=? AND c.attendance_correction_request_id=?
                       AND COALESCE(latest.new_status,e.status)<>c.old_status
                    """,Integer.class,tenantId,approval.getSubjectId());
            if (stale != null && stale > 0) {
                throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_STALE",
                        "The original attendance changed after the request. Submit a new correction request.");
            }
            int changed=jdbc.update("""
                    UPDATE app.attendance_correction_request
                       SET status='APPROVED', applied_at=now(), updated_by=?
                     WHERE tenant_id=? AND attendance_correction_request_id=? AND status='REQUESTED'
                    """,actorUserId,tenantId,approval.getSubjectId());
            if(changed!=1) throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_STALE",
                    "This attendance correction is no longer awaiting approval.");
        } else {
            jdbc.update("""
                    UPDATE app.attendance_correction_request
                       SET status='REJECTED', updated_by=?
                     WHERE tenant_id=? AND attendance_correction_request_id=? AND status='REQUESTED'
                    """, actorUserId, tenantId, approval.getSubjectId());
        }
    }
}
