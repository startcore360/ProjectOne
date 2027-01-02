package com.edu360.api.identity;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.institution.AcademicSession;
import com.edu360.api.institution.AcademicSessionRepository;
import com.edu360.api.institution.Institution;
import com.edu360.api.institution.InstitutionIdFormatService;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.institution.SchoolClass;
import com.edu360.api.institution.SchoolClassRepository;
import com.edu360.api.institution.Section;
import com.edu360.api.institution.SectionRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.dto.CreateUserResponse;

@Service
public class StudentCreationService {
    private final StudentProfileRepository students;
    private final InstitutionRepository institutions;
    private final AcademicSessionRepository sessions;
    private final SectionRepository sections;
    private final SchoolClassRepository schoolClasses;
    private final InstitutionIdFormatService idFormats;
    private final StudentEnrollmentService enrollments;
    private final UserAccountService accounts;
    private final AuditLogService audit;
    private final PermissionEvaluatorService permissions;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.edu360.api.platformops.TenantQuotaService tenantQuotaService;

    @PersistenceContext
    private EntityManager entityManager;

    public StudentCreationService(StudentProfileRepository students, InstitutionRepository institutions,
            AcademicSessionRepository sessions, SectionRepository sections, SchoolClassRepository schoolClasses,
            InstitutionIdFormatService idFormats, StudentEnrollmentService enrollments,
            UserAccountService accounts, AuditLogService audit, PermissionEvaluatorService permissions) {
        this.students = students;
        this.institutions = institutions;
        this.sessions = sessions;
        this.sections = sections;
        this.schoolClasses = schoolClasses;
        this.idFormats = idFormats;
        this.enrollments = enrollments;
        this.accounts = accounts;
        this.audit = audit;
        this.permissions = permissions;
    }

    @Transactional
    public StudentProfileResponse create(TenantPrincipal actor, StudentCreateRequest request) {
        if (actor == null || request == null) throw new IllegalArgumentException("Actor and request are required.");
        if (request.fullName() == null || request.fullName().isBlank() || request.fullName().trim().length() > 150) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "fullName must contain 1 to 150 characters.");
        }
        UUID tenantId = actor.tenantId();
        UUID institutionId = request.institutionId();

        Institution institution = institutions.findByIdTenantIdAndIdInstitutionId(tenantId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found."));
        if (!"ACTIVE".equals(institution.getStatus())) {
            throw new BusinessRuleViolationException("INSTITUTION_NOT_ACTIVE",
                    "Students can only be created in an active institution.");
        }
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        permissions.authorize(principal, "USER_CREATE", RbacScope.institution(institutionId), RbacTarget.NONE);
        if (tenantQuotaService != null) {
            tenantQuotaService.checkStudentCapacity(tenantId);
        }

        Section section = sections.findByTenantIdAndSectionId(tenantId, request.sectionId())
                .orElseThrow(() -> new ResourceNotFoundException("Section not found."));
        if (!institutionId.equals(section.getInstitutionId())
                || !request.academicSessionId().equals(section.getAcademicSessionId())) {
            throw new ResourceNotFoundException("Section not found in the requested institution and academic session.");
        }

        AcademicSession session = sessions.findByTenantIdAndAcademicSessionId(tenantId, request.academicSessionId())
                .orElseThrow(() -> new ResourceNotFoundException("Academic session not found."));
        if (session.getStartDate() == null || session.getEndDate() == null) {
            throw new BusinessRuleViolationException("ACADEMIC_SESSION_INVALID",
                    "The academic session must have start and end dates before student creation.");
        }
        if (session.getInstitutionId() != null && !institutionId.equals(session.getInstitutionId())) {
            throw new ResourceNotFoundException("Academic session not found in the requested institution.");
        }
        if (!"ACTIVE".equals(session.getStatus())) {
            throw new BusinessRuleViolationException("ACADEMIC_SESSION_NOT_ACTIVE",
                    "Students can only be enrolled in an active academic session.");
        }

        if (!"ACTIVE".equals(section.getStatus())) {
            throw new BusinessRuleViolationException("SECTION_NOT_ACTIVE",
                    "Students can only be created in an active section.");
        }
        // Blank: today's date, kept inside the academic session (before it starts: its first day; after it ends: its last).
        LocalDate admissionDate = request.admissionDate() != null ? request.admissionDate()
                : LocalDate.now().isBefore(session.getStartDate()) ? session.getStartDate()
                : LocalDate.now().isAfter(session.getEndDate()) ? session.getEndDate() : LocalDate.now();
        if (admissionDate.isBefore(session.getStartDate()) || admissionDate.isAfter(session.getEndDate())) {
            throw new BusinessRuleViolationException("ENROLLMENT_DATE_OUTSIDE_SESSION",
                    com.edu360.api.imports.StudentImportResolver.admissionDateProblem(admissionDate, session));
        }
        // Checked before any account is made, so a bad value never leaves a half-created student.
        String gender = normalizeGender(request.gender());
        String bloodGroup = null;
        if (request.bloodGroup() != null && !request.bloodGroup().isBlank()) {
            bloodGroup = PersonValues.bloodGroup(request.bloodGroup());
            if (bloodGroup == null) throw new BusinessRuleViolationException("INVALID_BLOOD_GROUP",
                    "Blood group '" + request.bloodGroup().trim() + "' is not one we can save. " + PersonValues.BLOOD_GROUP_HELP, "bloodGroup");
        }
        String countryCode = null;
        if (request.countryCode() != null && !request.countryCode().isBlank()) {
            countryCode = PersonValues.countryCode(request.countryCode());
            if (countryCode == null) throw new BusinessRuleViolationException("INVALID_COUNTRY_CODE",
                    "Country code '" + request.countryCode().trim() + "' must be two letters, for example IN.", "countryCode");
        }
        if (request.dateOfBirth() != null) {
            String dobProblem = dateOfBirthProblem(request.dateOfBirth(), admissionDate);
            if (dobProblem != null) throw new BusinessRuleViolationException("INVALID_DATE_OF_BIRTH", dobProblem, "dateOfBirth");
        }
        // Same rule as the enrolment (roll numbers are unique in a section, at most 20 characters), said here
        // before an account exists instead of as a database error afterwards.
        String rollProblem = enrollments.rollNumberProblem(tenantId, request.sectionId(), request.rollNumber());
        if (rollProblem != null) throw new BusinessRuleViolationException("ROLL_NUMBER_NOT_AVAILABLE", rollProblem, "rollNumber");

        boolean createLogin = resolveCreateLogin(institution, section, request.createLogin(), tenantId);
        String studentCode;
        String supplied = request.admissionNumber() == null ? "" : request.admissionNumber().trim();
        if (!supplied.isEmpty()) {
            // The school already has an admission number (old records, bulk file): keep it, but it
            // must stay unique per tenant (OD-12) because it is also the student's sign-in name.
            studentCode = supplied;
            if (students.existsByTenantIdAndStudentCode(tenantId, studentCode)) {
                throw new DuplicateResourceException(
                        "Admission number '" + studentCode + "' is already used in this tenant.", "admissionNumber");
            }
        } else {
            studentCode = idFormats.nextStudentCode(tenantId, institutionId, session.getStartDate().getYear());
            if (students.existsByTenantIdAndStudentCode(tenantId, studentCode)) {
                throw new DuplicateResourceException("Generated student code is already used in this tenant.");
            }
        }

        UUID userAccountId = null;
        String temporaryPassword = null;
        if (createLogin) {
            CreateUserResponse account = accounts.createStudentAccount(principal,
                    request.fullName(), studentCode, institutionId);
            userAccountId = account.userAccountId();
            temporaryPassword = account.temporaryPassword();
        }

        UUID studentProfileId = UUID.randomUUID();
        StudentProfile profile = new StudentProfile(studentProfileId, tenantId, institutionId,
                userAccountId, studentCode, "ACTIVE");
        profile.setFullName(request.fullName().trim());
        profile.setDateOfBirth(request.dateOfBirth());
        profile.setAdmissionDate(admissionDate);
        profile.setGender(gender);
        profile.setBloodGroup(bloodGroup);
        profile.setAllergies(request.allergies());
        profile.setMedicalNote(request.medicalNote());
        profile.setCategory(request.category());
        profile.setQuota(request.quota());
        profile.setPreviousInstitution(request.previousInstitution());
        profile.setAddressLine1(request.addressLine1());
        profile.setAddressLine2(request.addressLine2());
        profile.setCity(request.city());
        profile.setStateRegion(request.stateRegion());
        profile.setPostalCode(request.postalCode());
        profile.setCountryCode(countryCode);
        profile.setEmergencyContactName(request.emergencyContactName());
        profile.setEmergencyContactMobile(request.emergencyContactMobile());
        profile.setEmergencyContactRelationship(request.emergencyContactRelationship());
        profile.setCreatedBy(actor.userAccountId());
        profile.setUpdatedBy(actor.userAccountId());
        StudentProfile saved = students.saveAndFlush(profile);
        entityManager.refresh(saved);

        enrollments.enrolExistingStudent(actor, studentProfileId, institutionId, request.sectionId(),
                request.academicSessionId(), request.rollNumber(), admissionDate);

        audit.record(new AuditEntry(AuditEventType.STUDENT_PROFILE_CREATED, "USER_CREATE",
                "STUDENT_PROFILE", studentProfileId, institutionId, null,
                Map.of("student_code", studentCode,
                        "user_account_id", userAccountId == null ? "" : userAccountId.toString(),
                        "section_id", request.sectionId().toString()), 1, "P", "SUCCESS"));
        return StudentProfileResponse.from(saved, temporaryPassword);
    }

    /**
     * Admission conversion creates the profile before section placement. Section/session validation
     * remains exclusively in StudentEnrollmentService when the student is placed later.
     */
    @Transactional
    public StudentProfileResponse createProfileOnly(TenantPrincipal actor, StudentProfileOnlyRequest request) {
        if (actor == null || request == null) throw new IllegalArgumentException("Actor and request are required.");
        if (request.fullName() == null || request.fullName().isBlank() || request.fullName().trim().length() > 150)
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "fullName must contain 1 to 150 characters.");
        UUID tenantId=actor.tenantId(), institutionId=request.institutionId();
        Institution institution=institutions.findByIdTenantIdAndIdInstitutionId(tenantId,institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found."));
        if (!"ACTIVE".equals(institution.getStatus()))
            throw new BusinessRuleViolationException("INSTITUTION_NOT_ACTIVE","Students can only be created in an active institution.");
        RbacPrincipal principal=new RbacPrincipal(tenantId,actor.userAccountId());
        permissions.authorize(principal,"SEAT_ALLOCATE",RbacScope.institution(institutionId),RbacTarget.NONE);
        if(tenantQuotaService!=null) tenantQuotaService.checkStudentCapacity(tenantId);
        LocalDate admissionDate=request.admissionDate()==null?LocalDate.now():request.admissionDate();
        String studentCode=idFormats.nextStudentCode(tenantId,institutionId,admissionDate.getYear());
        if(students.existsByTenantIdAndStudentCode(tenantId,studentCode))
            throw new DuplicateResourceException("Generated student code is already used in this tenant.");
        CreateUserResponse account=accounts.createStudentAccount(principal,request.fullName(),studentCode,institutionId);
        UUID profileId=UUID.randomUUID();
        StudentProfile profile=new StudentProfile(profileId,tenantId,institutionId,account.userAccountId(),studentCode,"ACTIVE");
        profile.setFullName(request.fullName().trim());
        profile.setDateOfBirth(request.dateOfBirth());
        profile.setAdmissionDate(admissionDate);
        profile.setCreatedBy(actor.userAccountId());
        profile.setUpdatedBy(actor.userAccountId());
        StudentProfile saved=students.saveAndFlush(profile);
        entityManager.refresh(saved);
        audit.record(new AuditEntry(AuditEventType.STUDENT_PROFILE_CREATED,"USER_CREATE","STUDENT_PROFILE",
                profileId,institutionId,null,Map.of("student_code",studentCode,"user_account_id",account.userAccountId().toString(),
                        "admission_source","ADMISSIONS"),1,"P","SUCCESS"));
        return StudentProfileResponse.from(saved,account.temporaryPassword());
    }

    private boolean resolveCreateLogin(Institution institution, Section section,
            Boolean requested, UUID tenantId) {
        String type = institution.getInstitutionType();
        if ("COLLEGE".equalsIgnoreCase(type)) {
            return requested == null || requested;
        }
        if ("SCHOOL".equalsIgnoreCase(type)) {
            if (section.getClassId() == null) {
                throw new BusinessRuleViolationException("SCHOOL_CLASS_REQUIRED",
                        "A school section must belong to a class.");
            }
            SchoolClass schoolClass = schoolClasses.findByTenantIdAndClassId(tenantId, section.getClassId())
                    .orElseThrow(() -> new ResourceNotFoundException("School class not found."));
            if (!institution.getInstitutionId().equals(schoolClass.getInstitutionId())
                    || !"ACTIVE".equals(schoolClass.getStatus())) {
                throw new ResourceNotFoundException("Active school class not found in the requested institution.");
            }
            boolean enabled = schoolClass.isStudentLoginEnabled();
            if (Boolean.TRUE.equals(requested) && !enabled) {
                throw new BusinessRuleViolationException("STUDENT_LOGIN_DISABLED",
                        "Student login is disabled for this school class.");
            }
            return requested == null ? enabled : requested && enabled;
        }
        throw new BusinessRuleViolationException("INSTITUTION_TYPE_UNSUPPORTED",
                "Student creation supports college and school institutions only.");
    }

    /**
     * The database takes FEMALE, MALE, NON_BINARY or UNDISCLOSED in capitals. Files and forms say
     * "Female" or "non binary", so the value is tidied first; anything else gets a plain message
     * instead of a database error.
     */
    static String normalizeGender(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String value = PersonValues.gender(raw);
        if (value != null) return value;
        throw new BusinessRuleViolationException("INVALID_GENDER", "Gender '" + raw.trim()
                + "' is not one we can save. " + PersonValues.GENDER_HELP, "gender");
    }

    /**
     * A date of birth must be in the past, before the admission date, and not more than 100 years ago.
     * Shared with the import check step so both say the same thing. Null when the date is fine.
     */
    public static String dateOfBirthProblem(LocalDate dateOfBirth, LocalDate admissionDate) {
        if (dateOfBirth == null) return null;
        if (dateOfBirth.isAfter(LocalDate.now()))
            return "Date of birth " + dateOfBirth + " is in the future. Check the year, and write it as year-month-day, for example 2014-05-12.";
        if (admissionDate != null && !dateOfBirth.isBefore(admissionDate))
            return "Date of birth " + dateOfBirth + " is on or after the admission date " + admissionDate
                    + ". One of the two dates is wrong: check them both.";
        if (dateOfBirth.isBefore(LocalDate.now().minusYears(100)))
            return "Date of birth " + dateOfBirth + " is more than 100 years ago. Check the year.";
        return null;
    }
}
