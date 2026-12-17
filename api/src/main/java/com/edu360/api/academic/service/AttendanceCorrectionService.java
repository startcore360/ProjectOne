package com.edu360.api.academic.service;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepId;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates an append-only correction record and submits it to the existing approval inbox. */
@Service
public class AttendanceCorrectionService {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final ApprovalRequestRepository requests;
    private final ApprovalStepRepository steps;
    private com.edu360.api.approval.StandaloneSchoolApprovals standaloneApprovals;

    /** Standalone-school approval chain (decision TPA-16). Optional so existing construction is unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setStandaloneSchoolApprovals(com.edu360.api.approval.StandaloneSchoolApprovals approvals) {
        this.standaloneApprovals = approvals;
    }

    public AttendanceCorrectionService(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            ApprovalRequestRepository requests, ApprovalStepRepository steps) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.requests = requests;
        this.steps = steps;
    }

    @Transactional
    public Map<String, Object> request(UUID tenantId, TenantPrincipal actor, UUID institutionId,
            UUID attendanceSessionId, UUID attendanceEntryId, String newStatus, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_REASON_REQUIRED",
                    "Explain why this submitted attendance entry needs correction.");
        }
        if (reason.length() > 500) {
            throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_REASON_TOO_LONG",
                    "Keep the correction reason within 500 characters.");
        }
        if (newStatus == null || !List.of("PRESENT", "ABSENT", "ON_APPROVED_LEAVE", "NOT_HELD").contains(newStatus)) {
            throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_STATUS_INVALID",
                    "Choose a valid attendance status.");
        }
        Map<String, Object> entry;
        try {
            entry = jdbc.queryForMap("""
                    SELECT s.institution_id, s.marked_by_user_id, s.submitted_at, s.academic_year,
                           s.held_status, COALESCE(correction.new_status,e.status) AS old_status
                      FROM app.attendance_session s
                      JOIN app.attendance_entry e
                        ON e.tenant_id=s.tenant_id AND e.institution_id=s.institution_id
                       AND e.attendance_session_id=s.attendance_session_id
                      LEFT JOIN LATERAL (
                        SELECT c.new_status FROM app.attendance_correction c
                        JOIN app.attendance_correction_request r ON r.tenant_id=c.tenant_id
                         AND r.attendance_correction_request_id=c.attendance_correction_request_id
                        WHERE c.tenant_id=e.tenant_id AND c.institution_id=e.institution_id
                          AND c.attendance_entry_id=e.attendance_entry_id AND c.academic_year=e.academic_year
                          AND r.status='APPROVED' AND r.applied_at IS NOT NULL
                        ORDER BY r.applied_at DESC,c.created_at DESC LIMIT 1
                      ) correction ON true
                     WHERE s.tenant_id=? AND s.institution_id=? AND s.attendance_session_id=?
                       AND e.attendance_entry_id=? AND e.academic_year=s.academic_year
                    """, tenantId, institutionId, attendanceSessionId, attendanceEntryId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("The submitted attendance entry could not be found.");
        }
        if (entry.get("submitted_at") == null) {
            throw new BusinessRuleViolationException("ATTENDANCE_NOT_SUBMITTED",
                    "Only submitted attendance can be corrected. Submit the register first.");
        }
        if (!actor.userAccountId().equals(entry.get("marked_by_user_id"))) {
            throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_OWNER_REQUIRED",
                    "Only the teacher who marked this session can request its correction.");
        }
        String oldStatus = String.valueOf(entry.get("old_status"));
        if (oldStatus.equals(newStatus)) {
            throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_NO_CHANGE",
                    "Choose a status different from the submitted value.");
        }
        if ("NOT_HELD".equals(entry.get("held_status")) && !"NOT_HELD".equals(newStatus)) {
            throw new BusinessRuleViolationException("ATTENDANCE_SESSION_NOT_HELD",
                    "A session marked as not held cannot be changed to a student attendance status.");
        }
        if ("HELD".equals(entry.get("held_status")) && "NOT_HELD".equals(newStatus)) {
            throw new BusinessRuleViolationException("ATTENDANCE_SESSION_HELD",
                    "A held session cannot be changed to not held.");
        }

        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        permissions.authorize(principal, "ATTENDANCE_CORRECTION_REQUEST",
                RbacScope.institution(institutionId), RbacTarget.NONE);

        Boolean pending = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM app.attendance_correction c
                    JOIN app.attendance_correction_request r
                      ON r.tenant_id=c.tenant_id
                     AND r.attendance_correction_request_id=c.attendance_correction_request_id
                   WHERE c.tenant_id=? AND c.institution_id=? AND c.attendance_entry_id=?
                     AND r.status='REQUESTED')
                """, Boolean.class, tenantId, institutionId, attendanceEntryId);
        if (Boolean.TRUE.equals(pending)) {
            throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_PENDING",
                    "A correction for this entry is already awaiting approval.");
        }

        String institutionType = jdbc.queryForObject(
                "SELECT institution_type FROM app.institution WHERE tenant_id=? AND institution_id=?",
                String.class, tenantId, institutionId);
        String process = "SCHOOL".equalsIgnoreCase(institutionType)
                ? "ATTENDANCE_CORRECTION_SCHOOL" : "ATTENDANCE_CORRECTION_COLLEGE";
        String approverRole = "SCHOOL".equalsIgnoreCase(institutionType)
                ? "School Principal or Vice-Principal (School)" : "HOD";
        String activeRole = TenantContext.currentActiveRoleCode();
        if (activeRole == null || activeRole.isBlank()) {
            throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED",
                    "Select your active teaching role before requesting a correction.");
        }

        UUID correctionRequestId = UUID.randomUUID();
        UUID approvalRequestId = UUID.randomUUID();
        UUID correctionId = UUID.randomUUID();
        Instant now = Instant.now();
        short academicYear = ((Number) entry.get("academic_year")).shortValue();

        requests.save(ApprovalRequest.builder()
                .id(new ApprovalRequestId(tenantId, approvalRequestId))
                .institutionId(institutionId).processCode(process)
                .subjectType("ATTENDANCE_CORRECTION_REQUEST").subjectId(correctionRequestId)
                .requestedByUserId(actor.userAccountId()).requesterActiveRole(activeRole)
                .status("PENDING").currentStepNo((short) 1)
                .createdAt(now).createdBy(actor.userAccountId())
                .updatedAt(now).updatedBy(actor.userAccountId()).rowVersion(1).build());
        java.util.List<String> standaloneRoles = standaloneApprovals == null ? null
                : standaloneApprovals.stepRoles(tenantId, institutionId,
                        com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind.RECORDS, activeRole);
        if (standaloneRoles != null) {
            requests.flush();
            standaloneApprovals.insertSteps(tenantId, approvalRequestId, standaloneRoles, actor.userAccountId(),
                    java.time.OffsetDateTime.ofInstant(now, java.time.ZoneOffset.UTC));
        } else {
        steps.save(ApprovalStep.builder()
                .id(new ApprovalStepId(tenantId, UUID.randomUUID()))
                .approvalRequestId(approvalRequestId).stepNo((short) 1)
                .approverRoleCode(approverRole).decision("PENDING")
                .createdAt(now).createdBy(actor.userAccountId())
                .updatedAt(now).updatedBy(actor.userAccountId()).rowVersion(1).build());
        }

        jdbc.update("""
                INSERT INTO app.attendance_correction_request
                (tenant_id, attendance_correction_request_id, institution_id, attendance_session_id,
                 requested_by_user_id, reason, status, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?)
                """, tenantId, correctionRequestId, institutionId, attendanceSessionId,
                actor.userAccountId(), reason.trim(), actor.userAccountId(), actor.userAccountId());
        jdbc.update("""
                INSERT INTO app.attendance_correction
                (tenant_id, attendance_correction_id, institution_id, attendance_correction_request_id,
                 attendance_entry_id, academic_year, old_status, new_status, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, tenantId, correctionId, institutionId, correctionRequestId, attendanceEntryId,
                academicYear, oldStatus, newStatus, actor.userAccountId(), actor.userAccountId());
        // The database freezes correction lines as soon as the header leaves DRAFT.
        jdbc.update("""
                UPDATE app.attendance_correction_request
                   SET status='REQUESTED', approval_request_id=?, updated_by=?
                 WHERE tenant_id=? AND attendance_correction_request_id=? AND status='DRAFT'
                """, approvalRequestId, actor.userAccountId(), tenantId, correctionRequestId);

        return jdbc.queryForMap("""
                SELECT r.attendance_correction_request_id, r.attendance_session_id, r.reason, r.status,
                       c.old_status, c.new_status, r.created_at
                  FROM app.attendance_correction_request r
                  JOIN app.attendance_correction c
                    ON c.tenant_id=r.tenant_id
                   AND c.attendance_correction_request_id=r.attendance_correction_request_id
                 WHERE r.tenant_id=? AND r.attendance_correction_request_id=?
                """, tenantId, correctionRequestId);
    }
}
