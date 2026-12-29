package com.edu360.api.approval;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.edu360.api.institution.StaffAssignment;
import com.edu360.api.institution.StaffAssignmentRepository;
import com.edu360.api.institution.StaffProfileRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.ScopeType;

/**
 * WHAT: the scope at which an approver's action on one approval request is checked.
 *
 * HOW: the request's institution, exactly as before, for every caller whose ACTIVE assignment is
 * TENANT or INSTITUTION scoped (PermissionEvaluatorService.targetScope). Only when the checked
 * caller's ACTIVE assignment is DEPARTMENT scoped (an HOD) is the request's department looked up
 * and passed on, so the evaluator's exact-scope match succeeds for the HOD of THAT department and
 * nobody else. The department of a request is not stored on app.approval_request /
 * app.approval_step, so it is derived from the subject: for staff-originated requests (staff
 * leave, staff self-attendance check-in) the requester IS the staff member, and the department is
 * the one on their ACTIVE, current staff_assignment at the request's institution - the same
 * assignment StaffLeaveService / StaffCheckinApproverResolver used to pick the HOD.
 *
 * WHY fail closed: any other subject type, a requester with no staff profile, or active
 * assignments at that institution that disagree about the department (or have none) give no
 * department; targetScope then falls back to the institution scope, which no DEPARTMENT
 * assignment matches, so the HOD is denied exactly as before. The evaluator's matching rules are
 * not touched.
 */
@Component
public class ApprovalScopeResolver {

    /** Subject types raised by a staff member about themselves: the requester is the subject. */
    private static final Set<String> STAFF_OWN_SUBJECT_TYPES =
            Set.of("LEAVE_REQUEST", "STAFF_LEAVE_REQUEST", "STAFF_ATTENDANCE_CHECKIN");

    private final PermissionEvaluatorService permissions;
    private final StaffProfileRepository staffProfiles;
    private final StaffAssignmentRepository staffAssignments;

    public ApprovalScopeResolver(PermissionEvaluatorService permissions, StaffProfileRepository staffProfiles,
            StaffAssignmentRepository staffAssignments) {
        this.permissions = Objects.requireNonNull(permissions);
        this.staffProfiles = Objects.requireNonNull(staffProfiles);
        this.staffAssignments = Objects.requireNonNull(staffAssignments);
    }

    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    /** Optional: only student leave needs it (the department comes from the student's section, not a staff profile). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDataSource(javax.sql.DataSource dataSource) {
        this.jdbc = new org.springframework.jdbc.core.JdbcTemplate(dataSource);
    }

    void setJdbcTemplate(org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The scope to check the approval action at, for this (already routed) caller. */
    public RbacScope scopeFor(RbacPrincipal checked, ApprovalRequest request) {
        UUID institutionId = request.getInstitutionId();
        boolean departmentLevel = institutionId != null && permissions.activeAssignment(checked)
                .map(a -> a.getScopeType() == ScopeType.DEPARTMENT).orElse(false);
        UUID departmentId = departmentLevel ?departmentOf(checked.tenantId(), request) : null;
        return permissions.targetScope(checked, institutionId, departmentId);
    }

    /** The department the request belongs to, or null when it cannot be said for certain. */
    public UUID departmentOf(UUID tenantId, ApprovalRequest request) {
        if (ApprovalInboxService.isCollegeMarks(request) && request.getInstitutionId() != null) {
            return marksDepartment(tenantId, request);
        }
        if (request == null || request.getInstitutionId() == null || request.getRequestedByUserId() == null
                || request.getSubjectType() == null
                || !STAFF_OWN_SUBJECT_TYPES.contains(request.getSubjectType().toUpperCase(java.util.Locale.ROOT))) {
            return null;
        }
        if (com.edu360.api.studentleave.StudentLeaveChain.isStudentLeaveProcess(request.getProcessCode())) {
            return studentLeaveDepartment(tenantId, request);
        }
        UUID staffProfileId = staffProfiles.findByIdTenantIdAndUserAccountId(tenantId, request.getRequestedByUserId())
                .map(p -> p.getStaffProfileId()).orElse(null);
        if (staffProfileId == null) {
            return null;
        }
        LocalDate today = LocalDate.now();
        List<StaffAssignment> rows = staffAssignments.findByTenantIdAndStaffProfileIdOrderByEffectiveFromDesc(
                tenantId, staffProfileId);
        Set<UUID> departments = new HashSet<>();
        boolean any = false;
        for (StaffAssignment a : rows == null ? List.<StaffAssignment>of() : rows) {
            if (!"ACTIVE".equalsIgnoreCase(a.getStatus())
                    || (a.getEffectiveTo() != null && a.getEffectiveTo().isBefore(today))
                    || !request.getInstitutionId().equals(a.getInstitutionId())) {
                continue;
            }
            any = true;
            departments.add(a.getDepartmentId());
        }
        if (!any || departments.size() != 1) {
            return null;
        }
        return departments.iterator().next();
    }

    /** College marks (UD-47): the department that owns the paper, whoever sent the marks. */
    private UUID marksDepartment(UUID tenantId, ApprovalRequest request) {
        if (jdbc == null || request.getSubjectId() == null) {
            return null;
        }
        List<UUID> rows = jdbc.query("""
                SELECT pr.department_id
                  FROM app.exam_paper_submission ps
                  JOIN app.exam_schedule es ON es.tenant_id=ps.tenant_id AND es.exam_schedule_id=ps.exam_schedule_id
                  JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
                  JOIN app.semester sm ON sm.tenant_id=co.tenant_id AND sm.semester_id=co.semester_id
                  JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.program_year_id=sm.program_year_id
                  JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
                 WHERE ps.tenant_id=? AND ps.exam_paper_submission_id=? AND ps.institution_id=?
                """, (rs, n) -> rs.getObject(1, UUID.class), tenantId, request.getSubjectId(), request.getInstitutionId());
        return rows.size() == 1 ? rows.get(0) : null;
    }

    /**
     * Student leave: the requester is a student or parent, so the department is the one that owns the student's
     * section: section -> semester -> program year -> program -> department (as MedicalExemptionService does).
     * A school section has no program, so it gives no department and an HOD is denied (fail closed).
     */
    private UUID studentLeaveDepartment(UUID tenantId, ApprovalRequest request) {
        if (jdbc == null || request.getSubjectId() == null) {
            return null;
        }
        List<UUID> rows = jdbc.query("""
                SELECT pr.department_id
                  FROM app.leave_request lr
                  JOIN app.student_enrollment e ON e.tenant_id=lr.tenant_id AND e.enrollment_id=lr.for_enrollment_id
                  JOIN app.section s ON s.tenant_id=e.tenant_id AND s.section_id=e.section_id
                  JOIN app.semester sm ON sm.tenant_id=s.tenant_id AND sm.semester_id=s.semester_id
                  JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.program_year_id=sm.program_year_id
                  JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
                 WHERE lr.tenant_id=? AND lr.leave_request_id=? AND lr.institution_id=?
                """, (rs, n) -> rs.getObject(1, UUID.class), tenantId, request.getSubjectId(), request.getInstitutionId());
        return rows.size() == 1 ? rows.get(0) : null;
    }
}
