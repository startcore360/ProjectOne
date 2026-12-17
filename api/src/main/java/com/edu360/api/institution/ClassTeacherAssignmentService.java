package com.edu360.api.institution;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.institution.dto.ClassTeacherAssignRequest;
import com.edu360.api.institution.dto.ClassTeacherAssignResponse;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.time.TenantClock;

import lombok.RequiredArgsConstructor;

/**
 * WHAT: CLASS_TEACHER_ASSIGN ("Assign a Class Teacher to a class") - School Admin, own school.
 *
 * WHY the path is /sections/{id}/class-teacher, not /classes/{id}/class-teacher, even though the
 * action's own name says "class": app.class_teacher_assignment's only FK is section_id, and its
 * own table comment says so explicitly - "Unit: section (OD-24 asks class vs section)". OD-24 is
 * a still-open governance-register decision; this slice follows what the committed table can
 * actually store (section) rather than guessing OD-24's outcome, and flags it rather than
 * resolving it silently. If OD-24 is later decided the other way, this endpoint's unit changes
 * with it.
 *
 * WHY there is no "faculty of department" check here unlike HOD_ASSIGN/MENTOR_ASSIGN: schools
 * have no departments at all (app.department's own comment: "colleges only; schools have none in
 * v1 [HI-12]"). The rule this enforces instead is the one the schema CAN express for a school
 * staff member: the target staff_assignment must be ACTIVE and belong to the same institution
 * (school) as the section.
 */
@Service
@RequiredArgsConstructor
public class ClassTeacherAssignmentService {

    private final SectionRepository sectionRepository;
    private final StaffAssignmentRepository staffAssignmentRepository;
    private final ClassTeacherAssignmentRepository classTeacherAssignmentRepository;
    private final PermissionEvaluatorService permissionEvaluatorService;
    private TenantClock tenantClock;

    @Autowired(required = false)
    public void setTenantClock(TenantClock clock) { this.tenantClock = clock; }

    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Autowired(required = false)
    public void setJdbc(org.springframework.jdbc.core.JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Who is class teacher of a section today, for the Class teachers list. */
    public record CurrentClassTeacher(UUID sectionId, UUID staffAssignmentId, String teacherName, LocalDate since) {}

    /**
     * The class teacher of each section in the institution today: one row per section (the latest effective
     * assignment). Read-only; same permission as assigning (CLASS_TEACHER_ASSIGN), so only those who manage class
     * teachers see the list. Reads app.class_teacher_assignment, the table assigning writes to.
     */
    public java.util.List<CurrentClassTeacher> currentClassTeachers(RbacPrincipal principal, UUID institutionId) {
        permissionEvaluatorService.authorize(principal, "CLASS_TEACHER_ASSIGN",
                RbacScope.institution(institutionId), RbacTarget.NONE);
        if (jdbc == null) return java.util.List.of();
        LocalDate today = today(principal.tenantId());
        return jdbc.query("""
                select distinct on (cta.section_id) cta.section_id, cta.staff_assignment_id, sp.full_name, cta.effective_from
                from app.class_teacher_assignment cta
                join app.staff_assignment sa on sa.tenant_id=cta.tenant_id and sa.staff_assignment_id=cta.staff_assignment_id
                join app.staff_profile sp on sp.tenant_id=sa.tenant_id and sp.staff_profile_id=sa.staff_profile_id
                where cta.tenant_id=? and cta.institution_id=?
                  and cta.effective_from<=? and (cta.effective_to is null or cta.effective_to>=?)
                order by cta.section_id, cta.effective_from desc, cta.created_at desc
                """,
                (rs, n) -> new CurrentClassTeacher(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getString(3), rs.getObject(4, LocalDate.class)),
                principal.tenantId(), institutionId, today, today);
    }

    private LocalDate today(UUID tenantId) { return tenantClock != null ? tenantClock.today(tenantId) : LocalDate.now(TenantClock.DEFAULT_ZONE); }

    private void requireEffective(StaffAssignment target, LocalDate date) {
        if (target.getEffectiveFrom() == null || target.getEffectiveFrom().isAfter(date)
                || (target.getEffectiveTo() != null && target.getEffectiveTo().isBefore(date))) {
            throw new BusinessRuleViolationException("STAFF_ASSIGNMENT_NOT_EFFECTIVE", "Staff assignment is not effective on the allocation date.");
        }
    }

    @Transactional
    public ClassTeacherAssignResponse assignClassTeacher(
            RbacPrincipal principal, UUID sectionId, String ifMatch, ClassTeacherAssignRequest request) {
        Section section = sectionRepository.findByTenantIdAndSectionId(principal.tenantId(), sectionId)
                .orElseThrow(() -> new ResourceNotFoundException("Section " + sectionId + " was not found."));

        if (section.getClassId() == null) {
            throw new UnauthorizedException(
                    "Section " + sectionId + " is a college section; CLASS_TEACHER_ASSIGN applies to school sections only.");
        }

        permissionEvaluatorService.authorize(principal, "CLASS_TEACHER_ASSIGN",
                RbacScope.institution(section.getInstitutionId()), RbacTarget.NONE);

        StaffAssignment target = staffAssignmentRepository
                .findByTenantIdAndStaffAssignmentId(principal.tenantId(), request.staffAssignmentId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Staff assignment " + request.staffAssignmentId() + " was not found."));

        if (!"ACTIVE".equals(target.getStatus())) {
            throw new UnauthorizedException(
                    "Staff assignment " + target.getStaffAssignmentId() + " is not ACTIVE; cannot be made Class Teacher.");
        }
        if (target.getInstitutionId() == null || !target.getInstitutionId().equals(section.getInstitutionId())) {
            throw new UnauthorizedException(
                    "Staff assignment " + target.getStaffAssignmentId()
                            + " does not belong to institution " + section.getInstitutionId() + ".");
        }
        LocalDate today = today(principal.tenantId());
        requireEffective(target, today);

        // Complete the caller's authorization and target-scope checks before exposing
        // whether the supplied section ETag is stale. This preserves the action's
        // unauthorized response for staff assigned to a different institution.
        int expectedVersion = parseIfMatchVersion(ifMatch);
        if (section.getRowVersion() == null || section.getRowVersion() != expectedVersion) {
            throw new BusinessRuleViolationException("VERSION_CONFLICT",
                    "Section was changed by another user. Reload and retry with the latest ETag.");
        }

        if (sectionRepository.bumpRowVersion(principal.tenantId(), sectionId, expectedVersion, principal.userAccountId()) != 1) {
            throw new BusinessRuleViolationException("VERSION_CONFLICT", "Section was changed by another user. Reload and retry with the latest ETag.");
        }
        classTeacherAssignmentRepository
                .findByTenantIdAndSectionIdAndEffectiveToIsNull(principal.tenantId(), sectionId)
                .ifPresent(current -> {
                    current.setEffectiveTo(today);
                    current.setUpdatedBy(principal.userAccountId());
                    classTeacherAssignmentRepository.save(current);
                });

        ClassTeacherAssignment created = new ClassTeacherAssignment();
        created.setClassTeacherAssignmentId(UUID.randomUUID());
        created.setTenantId(principal.tenantId());
        created.setInstitutionId(section.getInstitutionId());
        created.setSectionId(sectionId);
        created.setStaffAssignmentId(target.getStaffAssignmentId());
        created.setEffectiveFrom(today);
        created.setCreatedBy(principal.userAccountId());
        created.setUpdatedBy(principal.userAccountId());
        classTeacherAssignmentRepository.save(created);
        classTeacherAssignmentRepository.flush();

        // Keep app.section.class_teacher_user_id in step with the assignment. The attendance guard (migration 66/120),
        // the section list and the teacher's own section access all read that column, so without this a class
        // teacher chosen in Setup shows as "none" and cannot mark their own class.
        if (jdbc != null) {
            jdbc.update("""
                    UPDATE app.section SET class_teacher_user_id =
                      (SELECT sp.user_account_id FROM app.staff_assignment sa
                         JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                        WHERE sa.tenant_id=? AND sa.staff_assignment_id=?)
                     WHERE tenant_id=? AND section_id=?
                    """, principal.tenantId(), target.getStaffAssignmentId(), principal.tenantId(), sectionId);
        }

        return new ClassTeacherAssignResponse(sectionId, created.getClassTeacherAssignmentId(), target.getStaffAssignmentId(), expectedVersion + 1);
    }
    private int parseIfMatchVersion(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) {
            throw new BusinessRuleViolationException("IF_MATCH_REQUIRED", "This record may have changed since you opened it. Reload the page and try the change again.");
        }
        String value = ifMatch.trim();
        if (value.startsWith("W/")) value = value.substring(2).trim();
        value = value.replace(String.valueOf((char) 34), "");
        try {
            int version = Integer.parseInt(value);
            if (version < 1) throw new NumberFormatException();
            return version;
        } catch (NumberFormatException ex) {
            throw new BusinessRuleViolationException("IF_MATCH_REQUIRED", "This record could not be saved because its version could not be read. Reload the page and try again.");
        }
    }


}
