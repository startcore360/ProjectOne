package com.edu360.api.attendance;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepId;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.attendance.staffcheckin.InstitutionAttendanceLocation;
import com.edu360.api.attendance.staffcheckin.InstitutionAttendanceLocationRepository;
import com.edu360.api.attendance.staffcheckin.StaffCheckinApproverResolver;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.institution.Institution;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.institution.StaffAssignment;
import com.edu360.api.institution.StaffAssignmentRepository;
import com.edu360.api.institution.StaffProfile;
import com.edu360.api.institution.StaffProfileRepository;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.attendance.staffcheckin.StaffCheckInService;

/** Creates correction requests in the shared approval engine; decisions are applied by the outcome handler. */
@Service
public class StaffAttendanceCorrectionService {
    public static final String SUBJECT = "ATTENDANCE_CORRECTION_REQUEST";
    public static final String PROCESS_SCHOOL = "ATTENDANCE_CORRECTION_SCHOOL";
    public static final String PROCESS_COLLEGE = "ATTENDANCE_CORRECTION_COLLEGE";

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final StaffProfileRepository staffProfiles;
    private final StaffAssignmentRepository assignments;
    private final InstitutionRepository institutions;
    private final InstitutionAttendanceLocationRepository locations;
    private final StaffCheckinApproverResolver approvers;
    private final StaffAttendancePolicyService policies;
    private final ApprovalRequestRepository approvalRequests;
    private final ApprovalStepRepository approvalSteps;

    public StaffAttendanceCorrectionService(JdbcTemplate jdbc, PermissionEvaluatorService permissions, StaffProfileRepository staffProfiles,
            StaffAssignmentRepository assignments, InstitutionRepository institutions,
            InstitutionAttendanceLocationRepository locations, StaffCheckinApproverResolver approvers,
            StaffAttendancePolicyService policies, ApprovalRequestRepository approvalRequests,
            ApprovalStepRepository approvalSteps) {
        this.jdbc=jdbc; this.permissions=permissions; this.staffProfiles=staffProfiles; this.assignments=assignments; this.institutions=institutions;
        this.locations=locations; this.approvers=approvers; this.policies=policies; this.approvalRequests=approvalRequests; this.approvalSteps=approvalSteps;
    }

    @Transactional
    public CorrectionCreated request(UUID tenantId, TenantPrincipal principal, CorrectionRequest request) {
        if (request == null || request.attendanceDate() == null || request.reason() == null
                || request.reason().trim().length() < 10 || request.reason().trim().length() > 1000
                || (request.checkInAt() == null && request.checkOutAt() == null)
                || (request.checkOutAt() != null && request.checkInAt() == null)
                || (request.checkOutAt() != null && request.checkInAt() != null
                    && request.checkOutAt().isBefore(request.checkInAt()))
                || (request.checkInAt() != null && request.checkInAt().isAfter(Instant.now()))
                || (request.checkOutAt() != null && request.checkOutAt().isAfter(Instant.now()))) {
            throw new BusinessRuleViolationException("INVALID_ATTENDANCE_CORRECTION",
                    "Choose an attendance day, provide a corrected check-in time when correcting check-out, and enter a reason of 10 to 1000 characters.");
        }
        UUID requester = principal.userAccountId();
        RbacPrincipal actor = new RbacPrincipal(tenantId, requester);
        permissions.authorize(actor, StaffCheckInService.SUBMIT_ACTION, permissions.ownScope(actor), RbacTarget.NONE);
        StaffProfile profile = staffProfiles.findByIdTenantIdAndUserAccountId(tenantId, requester)
                .orElseThrow(() -> new ResourceNotFoundException("Staff profile not found"));
        List<StaffAssignment> active = assignments.findByTenantIdAndStaffProfileIdOrderByEffectiveFromDesc(
                tenantId, profile.getId().getStaffProfileId()).stream()
                .filter(a -> "ACTIVE".equalsIgnoreCase(a.getStatus()))
                .filter(a -> a.getEffectiveFrom() == null || !a.getEffectiveFrom().isAfter(request.attendanceDate()))
                .filter(a -> a.getEffectiveTo() == null || !a.getEffectiveTo().isBefore(request.attendanceDate()))
                .toList();
        java.util.Set<UUID> scopedInstitutions = TenantContext.isSet()
                ? TenantContext.currentInstitutionIds() : java.util.Set.of();
        if (request.institutionId() != null && !scopedInstitutions.isEmpty()
                && !scopedInstitutions.contains(request.institutionId())) {
            throw new BusinessRuleViolationException("INSTITUTION_SCOPE_MISMATCH",
                    "The selected institution is outside your current institution scope.");
        }
        UUID requestedInstitution = request.institutionId() != null ? request.institutionId()
                : scopedInstitutions.size() == 1 ? scopedInstitutions.iterator().next() : null;
        if (requestedInstitution == null && active.stream().map(StaffAssignment::getInstitutionId).distinct().count() > 1) {
            throw new BusinessRuleViolationException("INSTITUTION_SCOPE_REQUIRED",
                    "Choose the institution for this attendance correction before submitting it.");
        }
        StaffAssignment assignment = active.stream()
                .filter(a -> requestedInstitution == null || requestedInstitution.equals(a.getInstitutionId()))
                .findFirst().orElseThrow(() -> new BusinessRuleViolationException("STAFF_ASSIGNMENT_REQUIRED",
                        "An active institution assignment is required to request an attendance correction."));
        UUID institutionId = assignment.getInstitutionId();
        StaffAttendancePolicyService.Policy attendancePolicy = policies.get(tenantId,institutionId,requester,request.attendanceDate());
        java.time.Instant shiftEndInstant = request.attendanceDate().atTime(attendancePolicy.shiftEnd())
                .atZone(java.time.ZoneId.of(attendancePolicy.timezone())).toInstant();
        if (java.time.Instant.now().isBefore(shiftEndInstant)) {
            throw new BusinessRuleViolationException("ATTENDANCE_CORRECTION_DAY_NOT_COMPLETE",
                    "Attendance corrections can be requested after the institution day has ended.");
        }
        Institution institution = institutions.findByIdTenantIdAndIdInstitutionId(tenantId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found"));
        InstitutionAttendanceLocation location = locations.findByTenantIdAndInstitutionId(tenantId, institutionId)
                .orElseThrow(() -> new BusinessRuleViolationException("ATTENDANCE_LOCATION_REQUIRED",
                        "The institution attendance configuration is required before a correction can be routed."));
        String activeRole = TenantContext.currentActiveRoleCode();
        if (activeRole == null || activeRole.isBlank()) throw new BusinessRuleViolationException(
                "ACTIVE_ROLE_REQUIRED", "Choose an active role before requesting a correction.");
        var route = approvers.firstApprover(tenantId, activeRole, assignment, institution, location);
        UUID correctionId = UUID.randomUUID(), approvalId = UUID.randomUUID();
        String process = institution.getInstitutionType() != null
                && institution.getInstitutionType().toUpperCase(java.util.Locale.ROOT).contains("SCHOOL")
                    ? PROCESS_SCHOOL : PROCESS_COLLEGE;
        approvalRequests.saveAndFlush(ApprovalRequest.builder().id(new ApprovalRequestId(tenantId, approvalId))
                .institutionId(institutionId).processCode(process).subjectType(SUBJECT).subjectId(correctionId)
                .requestedByUserId(requester).requesterActiveRole(activeRole)
                .status(route.isPresent() ? "PENDING" : "BLOCKED").currentStepNo((short)1)
                .createdBy(requester).updatedBy(requester).build());
        route.ifPresent(spec -> approvalSteps.saveAndFlush(ApprovalStep.builder()
                .id(new ApprovalStepId(tenantId, UUID.randomUUID())).approvalRequestId(approvalId)
                .stepNo((short)1).approverRoleCode(spec.roleCode()).approverUserId(spec.userId())
                .decision("PENDING").createdBy(requester).updatedBy(requester).build()));
        jdbc.update("""
            INSERT INTO app.staff_attendance_correction_request
              (tenant_id,correction_request_id,institution_id,staff_user_id,attendance_date,
               requested_check_in_at,requested_check_out_at,reason,approval_request_id,requested_by)
            VALUES (?,?,?,?,?,?,?,?,?,?)
            """, tenantId, correctionId, institutionId, requester, request.attendanceDate(),
                com.edu360.api.time.SqlTime.utc(request.checkInAt()), com.edu360.api.time.SqlTime.utc(request.checkOutAt()), request.reason().trim(), approvalId, requester);
        return new CorrectionCreated(correctionId, approvalId, route.isPresent() ? "PENDING" : "BLOCKED");
    }

    @Transactional(readOnly = true)
    public List<CorrectionSummary> ownRequests(UUID tenantId, UUID staffUserId) {
        RbacPrincipal actor = new RbacPrincipal(tenantId, staffUserId);
        permissions.authorize(actor, StaffCheckInService.SUBMIT_ACTION, permissions.ownScope(actor), RbacTarget.NONE);
        return jdbc.query("""
            SELECT correction_request_id,attendance_date,reason,requested_check_in_at,
                   requested_check_out_at,approval_request_id,requested_at
              FROM app.staff_attendance_correction_request
             WHERE tenant_id=? AND requested_by=?
             ORDER BY requested_at DESC
            """, (rs,n) -> new CorrectionSummary(rs.getObject(1,UUID.class),rs.getDate(2).toLocalDate(),
                    rs.getString(3),rs.getObject(4,java.time.OffsetDateTime.class)==null?null:rs.getObject(4,java.time.OffsetDateTime.class).toInstant(),
                    rs.getObject(5,java.time.OffsetDateTime.class)==null?null:rs.getObject(5,java.time.OffsetDateTime.class).toInstant(),
                    rs.getObject(6,UUID.class),rs.getTimestamp(7).toInstant()), tenantId, staffUserId);
    }

    public record CorrectionRequest(UUID institutionId, java.time.LocalDate attendanceDate, Instant checkInAt, Instant checkOutAt, String reason) {}
    public record CorrectionCreated(UUID correctionRequestId, UUID approvalRequestId, String approvalStatus) {}
    public record CorrectionSummary(UUID correctionRequestId, java.time.LocalDate attendanceDate, String reason,
            Instant requestedCheckInAt, Instant requestedCheckOutAt, UUID approvalRequestId, Instant requestedAt) {}
}
