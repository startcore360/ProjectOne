package com.edu360.api.academic.service;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Activates the append-only attendance correction overlay after the shared approval inbox records approval. */
@Component
public class AttendanceCorrectionApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;
    private AttendanceMessagePort messagePort=AttendanceMessagePort.NO_OP;

    @Autowired(required=false)
    public void setMessagePort(AttendanceMessagePort port) { this.messagePort=port==null?AttendanceMessagePort.NO_OP:port; }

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
                       AND COALESCE(latest.new_status,e.status) IS DISTINCT FROM c.old_status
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
            List<Map<String,Object>> affected=jdbc.queryForList("""
                    SELECT DISTINCT acr.institution_id,acr.attendance_session_id,ae.enrollment_id
                    FROM app.attendance_correction_request acr
                    JOIN app.attendance_correction c ON c.tenant_id=acr.tenant_id
                      AND c.attendance_correction_request_id=acr.attendance_correction_request_id
                    JOIN app.attendance_entry ae ON ae.tenant_id=c.tenant_id AND ae.institution_id=c.institution_id
                      AND ae.attendance_entry_id=c.attendance_entry_id AND ae.academic_year=c.academic_year
                    WHERE acr.tenant_id=? AND acr.attendance_correction_request_id=?
                    """,tenantId,approval.getSubjectId());
            if(!affected.isEmpty()) {
                UUID institutionId=(UUID)affected.get(0).get("institution_id");
                UUID sessionId=(UUID)affected.get(0).get("attendance_session_id");
                List<UUID> enrollmentIds=affected.stream().map(row->(UUID)row.get("enrollment_id")).distinct().toList();
                messagePort.attendanceRecorded(tenantId,institutionId,sessionId,enrollmentIds);
            }
        } else {
            jdbc.update("""
                    UPDATE app.attendance_correction_request
                       SET status='REJECTED', updated_by=?
                     WHERE tenant_id=? AND attendance_correction_request_id=? AND status='REQUESTED'
                    """, actorUserId, tenantId, approval.getSubjectId());
        }
    }
}
