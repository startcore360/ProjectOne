package com.edu360.api.identity;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.institution.AcademicSession;
import com.edu360.api.institution.AcademicSessionRepository;
import com.edu360.api.institution.Section;
import com.edu360.api.institution.SectionRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

/**
 * Enrols an existing student profile into a validated section. Account/profile creation remains
 * in the existing user-creation flow; callers can compose this method in that same transaction.
 */
@Service
public class StudentEnrollmentService {
    private final StudentEnrollmentRepository enrollments;
    private final StudentProfileRepository students;
    private final SectionRepository sections;
    private final AcademicSessionRepository sessions;
    private final PermissionEvaluatorService permissions;

    public StudentEnrollmentService(StudentEnrollmentRepository enrollments,
            StudentProfileRepository students, SectionRepository sections,
            AcademicSessionRepository sessions, PermissionEvaluatorService permissions) {
        this.enrollments = enrollments;
        this.students = students;
        this.sections = sections;
        this.sessions = sessions;
        this.permissions = permissions;
    }

    @Transactional
    public StudentEnrollment enrolExistingStudent(TenantPrincipal actor, UUID studentProfileId,
            UUID institutionId, UUID sectionId, UUID academicSessionId,
            String rollNumber, LocalDate startedOn) {
        if (startedOn == null) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "startedOn is required.");
        }
        RbacPrincipal principal = new RbacPrincipal(actor.tenantId(), actor.userAccountId());
        permissions.authorize(principal, "USER_CREATE", RbacScope.institution(institutionId), RbacTarget.NONE);

        StudentProfile student = students.findById(studentProfileId)
                .filter(row -> actor.tenantId().equals(row.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Student not found."));
        if (!institutionId.equals(student.getInstitutionId())) {
            throw new ResourceNotFoundException("Student not found in the requested institution.");
        }
        if (!"ACTIVE".equals(student.getStatus())) {
            throw new BusinessRuleViolationException("STUDENT_NOT_ACTIVE", "Only an active student can be enrolled.");
        }

        Section section = sections.findByTenantIdAndSectionId(actor.tenantId(), sectionId)
                .orElseThrow(() -> new ResourceNotFoundException("Section not found."));
        if (!institutionId.equals(section.getInstitutionId())
                || !academicSessionId.equals(section.getAcademicSessionId())) {
            throw new ResourceNotFoundException("Section not found in the requested institution and academic session.");
        }
        if (!"ACTIVE".equals(section.getStatus())) {
            throw new BusinessRuleViolationException("SECTION_NOT_ACTIVE", "Students can only be enrolled in an active section.");
        }

        AcademicSession session = sessions.findByTenantIdAndAcademicSessionId(actor.tenantId(), academicSessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Academic session not found."));
        if (session.getInstitutionId() != null && !institutionId.equals(session.getInstitutionId())) {
            throw new ResourceNotFoundException("Academic session not found in the requested institution.");
        }
        if (!"ACTIVE".equals(session.getStatus())) {
            throw new BusinessRuleViolationException("ACADEMIC_SESSION_NOT_ACTIVE",
                    "Students can only be enrolled in an active academic session.");
        }
        if (session.getStartDate() == null || session.getEndDate() == null) {
            throw new BusinessRuleViolationException("ACADEMIC_SESSION_INVALID",
                    "The academic session must have start and end dates before student enrolment.");
        }
        if (startedOn.isBefore(session.getStartDate()) || startedOn.isAfter(session.getEndDate())) {
            throw new BusinessRuleViolationException("ENROLLMENT_DATE_OUTSIDE_SESSION",
                    "The admission date " + startedOn + " is outside the academic year, which runs from " + session.getStartDate() + " to " + session.getEndDate() + ". Choose a date inside the year.");
        }

        String rollProblem = rollNumberProblem(actor.tenantId(), sectionId, rollNumber);
        if (rollProblem != null) {
            throw new BusinessRuleViolationException("ROLL_NUMBER_NOT_AVAILABLE", rollProblem, "rollNumber");
        }

        StudentEnrollment enrollment = new StudentEnrollment();
        enrollment.setId(new StudentEnrollmentId(actor.tenantId(), UUID.randomUUID()));
        enrollment.setStudentProfileId(studentProfileId);
        enrollment.setInstitutionId(institutionId);
        enrollment.setAcademicSessionId(academicSessionId);
        enrollment.setSectionId(sectionId);
        enrollment.setRollNumber(rollNumber == null || rollNumber.isBlank() ? null : rollNumber.trim());
        enrollment.setOutcome("IN_PROGRESS");
        enrollment.setStartedOn(startedOn);
        enrollment.setCreatedBy(actor.userAccountId());
        enrollment.setUpdatedBy(actor.userAccountId());
        return enrollments.save(enrollment);
    }

    /**
     * PDF-AG-1: set or change a student's roll number on their current class, with the same uniqueness and
     * length rules as enrolment. Clearing it (empty) is allowed. Keeping the same value is a no-op. Needs the
     * same authority as enrolling a student (USER_CREATE at the student's institution).
     */
    @Transactional
    public StudentEnrollment updateRollNumber(TenantPrincipal actor, UUID studentProfileId, String rollNumber) {
        RbacPrincipal principal = new RbacPrincipal(actor.tenantId(), actor.userAccountId());
        StudentProfile student = students.findById(studentProfileId)
                .filter(row -> actor.tenantId().equals(row.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Student not found."));
        permissions.authorize(principal, "USER_CREATE", RbacScope.institution(student.getInstitutionId()), RbacTarget.NONE);

        StudentEnrollment enrollment = enrollments
                .findFirstByIdTenantIdAndStudentProfileIdAndOutcome(actor.tenantId(), studentProfileId, "IN_PROGRESS")
                .orElseThrow(() -> new ResourceNotFoundException(
                        "This student has no current class, so a roll number cannot be set. Place the student in a class first."));

        String roll = rollNumber == null || rollNumber.isBlank() ? null : rollNumber.trim();
        if (java.util.Objects.equals(roll, enrollment.getRollNumber())) {
            return enrollment;
        }
        String problem = rollNumberProblem(actor.tenantId(), enrollment.getSectionId(), roll);
        if (problem != null) {
            throw new BusinessRuleViolationException("ROLL_NUMBER_NOT_AVAILABLE", problem, "rollNumber");
        }
        enrollment.setRollNumber(roll);
        enrollment.setUpdatedBy(actor.userAccountId());
        return enrollments.save(enrollment);
    }

    /** The database keeps roll numbers to 20 characters. */
    public static final int MAX_ROLL_NUMBER_LENGTH = 20;

    /**
     * Why this roll number cannot be used in this section, in plain words, or null when it can (or is empty).
     * Roll numbers are unique within a section (ux_student_enrollment_2) and at most 20 characters.
     */
    @Transactional(readOnly = true)
    public String rollNumberProblem(UUID tenantId, UUID sectionId, String rollNumber) {
        if (rollNumber == null || rollNumber.isBlank()) return null;
        String roll = rollNumber.trim();
        if (roll.length() > MAX_ROLL_NUMBER_LENGTH) {
            return "Roll number '" + roll + "' is too long. Use at most " + MAX_ROLL_NUMBER_LENGTH
                    + " characters, or leave it empty and add it later.";
        }
        if (sectionId != null && enrollments.existsByIdTenantIdAndSectionIdAndRollNumber(tenantId, sectionId, roll)) {
            return "Roll number " + roll + " is already given to another student in this section."
                    + " Use a different roll number, or leave it empty and add it later.";
        }
        return null;
    }
}
