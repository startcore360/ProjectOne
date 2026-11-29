package com.edu360.api.academic.service;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Applies the staged attendance change only after the shared approval inbox records a final decision. */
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
            int changed = jdbc.update("""
                    UPDATE app.attendance_entry e
                       SET status=c.new_status, recorded_via='CORRECTION',
                           recorded_by_user_id=?, updated_by=?, row_version=row_version+1
                      FROM app.attendance_correction c
                      JOIN app.attendance_correction_request r
                        ON r.tenant_id=c.tenant_id
                       AND r.attendance_correction_request_id=c.attendance_correction_request_id
                     WHERE c.tenant_id=? AND r.attendance_correction_request_id=?
                       AND r.status='REQUESTED'
                       AND e.tenant_id=c.tenant_id
                       AND e.institution_id=c.institution_id
                       AND e.attendance_entry_id=c.attendance_entry_id
                       AND e.academic_year=c.academic_year
                       AND e.status=c.old_status
                    """, actorUserId, actorUserId, tenantId, approval.getSubjectId());
            if (changed == 0) {
                throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_STALE",
                        "The attendance entry changed after the correction was requested. Submit a new correction request.");
            }
            jdbc.update("""
                    UPDATE app.attendance_correction_request
                       SET status='APPROVED', applied_at=now(), updated_by=?
                     WHERE tenant_id=? AND attendance_correction_request_id=? AND status='REQUESTED'
                    """, actorUserId, tenantId, approval.getSubjectId());
        } else {
            jdbc.update("""
                    UPDATE app.attendance_correction_request
                       SET status='REJECTED', updated_by=?
                     WHERE tenant_id=? AND attendance_correction_request_id=? AND status='REQUESTED'
                    """, actorUserId, tenantId, approval.getSubjectId());
        }
    }
}
