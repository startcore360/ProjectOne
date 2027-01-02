package com.edu360.api.institution;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.academic.ProgramRuleSet;
import com.edu360.api.academic.ProgramRuleSetRepository;
import com.edu360.api.academic.ProgramRuleSetResponse;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.ApiException;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.institution.dto.AcademicSessionResponse;
import com.edu360.api.institution.dto.CourseOfferingResponse;
import com.edu360.api.institution.dto.CreateCourseOfferingRequest;
import com.edu360.api.institution.dto.CreateDepartmentRequest;
import com.edu360.api.institution.dto.CreateProgramRequest;
import com.edu360.api.institution.dto.CreateProgramYearRequest;
import com.edu360.api.institution.dto.CreateSchoolClassRequest;
import com.edu360.api.institution.dto.CreateSectionRequest;
import com.edu360.api.institution.dto.UpdateSectionRequest;
import com.edu360.api.institution.dto.CreateSemesterRequest;
import com.edu360.api.institution.dto.CreateSubjectRequest;
import com.edu360.api.institution.dto.DepartmentResponse;
import com.edu360.api.institution.dto.ProgramResponse;
import com.edu360.api.institution.dto.ProgramYearResponse;
import com.edu360.api.institution.dto.SchoolClassResponse;
import com.edu360.api.institution.dto.SectionResponse;
import com.edu360.api.institution.dto.SemesterResponse;
import com.edu360.api.institution.dto.SubjectResponse;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Service orchestrating STRUCTURE_MANAGE (Action Code #26) operations:
 * - Managing academic departments (colleges only per Rule HI-12).
 * - Managing degree programs.
 * - Managing program years and semesters.
 * - Managing school classes and sections.
 * - Managing subjects and course offerings.
 * - Institution-scoped reads for academic sessions and program rule sets.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StructureService {

    private final PermissionEvaluatorService permissionEvaluatorService;
    private final InstitutionRepository institutionRepository;
    private final DepartmentRepository departmentRepository;
    private final ProgramRepository programRepository;
    private final AuditLogService auditLogService;

    private ProgramYearRepository programYearRepository;
    private SemesterRepository semesterRepository;
    private SchoolClassRepository schoolClassRepository;
    private SectionRepository sectionRepository;
    private SubjectRepository subjectRepository;
    private CourseOfferingRepository courseOfferingRepository;
    private AcademicSessionRepository academicSessionRepository;
    private ProgramRuleSetRepository programRuleSetRepository;
    private JdbcTemplate jdbc;

    // Overloaded constructor for full dependency injection
    @org.springframework.beans.factory.annotation.Autowired
    public StructureService(
            PermissionEvaluatorService permissionEvaluatorService,
            InstitutionRepository institutionRepository,
            DepartmentRepository departmentRepository,
            ProgramRepository programRepository,
            AuditLogService auditLogService,
            ProgramYearRepository programYearRepository,
            SemesterRepository semesterRepository,
            SchoolClassRepository schoolClassRepository,
            SectionRepository sectionRepository,
            SubjectRepository subjectRepository,
            CourseOfferingRepository courseOfferingRepository,
            AcademicSessionRepository academicSessionRepository,
            ProgramRuleSetRepository programRuleSetRepository) {
        this.permissionEvaluatorService = permissionEvaluatorService;
        this.institutionRepository = institutionRepository;
        this.departmentRepository = departmentRepository;
        this.programRepository = programRepository;
        this.auditLogService = auditLogService;
        this.programYearRepository = programYearRepository;
        this.semesterRepository = semesterRepository;
        this.schoolClassRepository = schoolClassRepository;
        this.sectionRepository = sectionRepository;
        this.subjectRepository = subjectRepository;
        this.courseOfferingRepository = courseOfferingRepository;
        this.academicSessionRepository = academicSessionRepository;
        this.programRuleSetRepository = programRuleSetRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setProgramYearRepository(ProgramYearRepository repo) { this.programYearRepository = repo; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSemesterRepository(SemesterRepository repo) { this.semesterRepository = repo; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSchoolClassRepository(SchoolClassRepository repo) { this.schoolClassRepository = repo; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSectionRepository(SectionRepository repo) { this.sectionRepository = repo; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSubjectRepository(SubjectRepository repo) { this.subjectRepository = repo; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCourseOfferingRepository(CourseOfferingRepository repo) { this.courseOfferingRepository = repo; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setAcademicSessionRepository(AcademicSessionRepository repo) { this.academicSessionRepository = repo; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setProgramRuleSetRepository(ProgramRuleSetRepository repo) { this.programRuleSetRepository = repo; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setJdbc(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional
    public DepartmentResponse createDepartment(RbacPrincipal principal, UUID institutionId, CreateDepartmentRequest request) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);

        Institution institution = institutionRepository.findById(new InstitutionId(principal.tenantId(), institutionId))
                .orElseThrow(() -> new ResourceNotFoundException("Institution " + institutionId + " was not found"));

        if ("SCHOOL".equalsIgnoreCase(institution.getInstitutionType())) {
            log.warn("Rule HI-12 violation: attempted to create department in school institution {}", institutionId);
            throw new BusinessRuleViolationException(
                    "SCHOOL_CANNOT_HAVE_DEPARTMENTS",
                    "Schools do not have departments in v1 [Rule HI-12].");
        }

        String code = request.departmentCode().trim();
        if (departmentRepository.existsByTenantIdAndInstitutionIdAndDepartmentCode(principal.tenantId(), institutionId, code)) {
            throw new BusinessRuleViolationException(
                    "DUPLICATE_DEPARTMENT_CODE",
                    "A department with code '" + code + "' already exists in this institution.");
        }

        UUID deptId = UUID.randomUUID();
        Department dept = Department.builder()
                .departmentId(deptId)
                .tenantId(principal.tenantId())
                .institutionId(institutionId)
                .departmentCode(code)
                .departmentName(request.departmentName().trim())
                .status("ACTIVE")
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build();
        Department saved = departmentRepository.save(dept);

        auditLogService.record(
                AuditEventType.DEPARTMENT_CREATED,
                null,
                code,
                "0.0.0.0",
                "Department '" + code + "' (" + deptId + ") created in institution " + institutionId);

        return mapDepartment(saved);
    }

    @Transactional(readOnly = true)
    public List<DepartmentResponse> listDepartments(RbacPrincipal principal, UUID institutionId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        List<Department> departments = departmentRepository.findByTenantIdAndInstitutionId(principal.tenantId(), institutionId);
        Map<UUID, String> hodNames = hodNames(principal.tenantId(), departments);
        return departments.stream()
                .map(d -> mapDepartment(d, hodNames))
                .toList();
    }

    @Transactional
    public ProgramResponse createProgram(RbacPrincipal principal, UUID institutionId, CreateProgramRequest request) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);

        institutionRepository.findById(new InstitutionId(principal.tenantId(), institutionId))
                .orElseThrow(() -> new ResourceNotFoundException("Institution " + institutionId + " was not found"));

        Department dept = departmentRepository.findByTenantIdAndDepartmentId(principal.tenantId(), request.departmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Department " + request.departmentId() + " was not found"));

        if (!institutionId.equals(dept.getInstitutionId())) {
            throw new BusinessRuleViolationException(
                    "DEPARTMENT_NOT_IN_INSTITUTION",
                    "Department " + request.departmentId() + " does not belong to institution " + institutionId);
        }

        String code = request.programCode().trim();
        if (programRepository.existsByTenantIdAndInstitutionIdAndProgramCode(principal.tenantId(), institutionId, code)) {
            throw new BusinessRuleViolationException(
                    "DUPLICATE_PROGRAM_CODE",
                    "A program with code '" + code + "' already exists in this institution.");
        }

        UUID progId = UUID.randomUUID();
        Program prog = Program.builder()
                .programId(progId)
                .tenantId(principal.tenantId())
                .institutionId(institutionId)
                .departmentId(request.departmentId())
                .programCode(code)
                .programName(request.programName().trim())
                .durationYears(request.durationYears())
                .semestersPerYear(request.effectiveSemestersPerYear())
                .degreeLevel(request.degreeLevel())
                .totalCredits(request.totalCredits())
                .curriculumVersion(1)
                .status("ACTIVE")
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build();
        Program saved = programRepository.save(prog);

        auditLogService.record(
                AuditEventType.PROGRAM_CREATED,
                null,
                code,
                "0.0.0.0",
                "Program '" + code + "' (" + progId + ") created in institution " + institutionId);

        return mapProgram(saved);
    }

    @Transactional(readOnly = true)
    public List<ProgramResponse> listPrograms(RbacPrincipal principal, UUID institutionId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        return programRepository.findByTenantIdAndInstitutionId(principal.tenantId(), institutionId)
                .stream()
                .map(this::mapProgram)
                .toList();
    }

    @Transactional
    public DepartmentResponse updateDepartment(RbacPrincipal principal, UUID institutionId, UUID departmentId,
            String ifMatch, CreateDepartmentRequest request) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        Department current = departmentRepository.findByTenantIdAndDepartmentId(principal.tenantId(), departmentId)
                .filter(d -> institutionId.equals(d.getInstitutionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Department " + departmentId + " was not found"));
        int version = parseIfMatchVersion(ifMatch);
        checkVersion(version, current.getRowVersion());
        if ("ARCHIVED".equals(current.getStatus())) throw new BusinessRuleViolationException("DEPARTMENT_ARCHIVED", "Archived departments cannot be edited.");
        String code = request.departmentCode().trim().toUpperCase(java.util.Locale.ROOT);
        if (departmentRepository.existsByTenantIdAndInstitutionIdAndDepartmentCodeAndDepartmentIdNot(
                principal.tenantId(), institutionId, code, departmentId)) {
            throw new BusinessRuleViolationException("DUPLICATE_DEPARTMENT_CODE", "Department code already exists in this institution.");
        }
        int updated = departmentRepository.updateProfile(principal.tenantId(), departmentId, version, code,
                request.departmentName().trim(), principal.userAccountId());
        if (updated != 1) throw versionConflict();
        Department saved = departmentRepository.findByTenantIdAndDepartmentId(principal.tenantId(), departmentId).orElseThrow();
        auditLogService.record(AuditEventType.DEPARTMENT_UPDATED, null, code, "0.0.0.0",
                "Department " + departmentId + " updated; row version " + version + " -> " + saved.getRowVersion());
        return mapDepartment(saved);
    }

    @Transactional
    public void archiveDepartment(RbacPrincipal principal, UUID institutionId, UUID departmentId, String ifMatch) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        Department current = departmentRepository.findByTenantIdAndDepartmentId(principal.tenantId(), departmentId)
                .filter(d -> institutionId.equals(d.getInstitutionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Department " + departmentId + " was not found"));
        int version = parseIfMatchVersion(ifMatch);
        checkVersion(version, current.getRowVersion());
        if ("ARCHIVED".equals(current.getStatus())) return;
        if (programRepository.existsByTenantIdAndDepartmentIdAndStatus(principal.tenantId(), departmentId, "ACTIVE")) {
            throw new BusinessRuleViolationException("DEPARTMENT_HAS_ACTIVE_PROGRAMS", "Archive or move active programs before archiving this department.");
        }
        if (departmentRepository.archive(principal.tenantId(), departmentId, version, principal.userAccountId()) != 1) throw versionConflict();
        auditLogService.record(AuditEventType.DEPARTMENT_ARCHIVED, null, departmentId.toString(), "0.0.0.0",
                "Department " + departmentId + " archived.");
    }

    @Transactional
    public ProgramResponse updateProgram(RbacPrincipal principal, UUID institutionId, UUID programId,
            String ifMatch, CreateProgramRequest request) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        Program current = programRepository.findByTenantIdAndProgramId(principal.tenantId(), programId)
                .filter(p -> institutionId.equals(p.getInstitutionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Program " + programId + " was not found"));
        int version = parseIfMatchVersion(ifMatch);
        checkVersion(version, current.getRowVersion());
        if ("ARCHIVED".equals(current.getStatus())) throw new BusinessRuleViolationException("PROGRAM_ARCHIVED", "Archived programs cannot be edited.");
        Department department = departmentRepository.findByTenantIdAndDepartmentId(principal.tenantId(), request.departmentId())
                .filter(d -> institutionId.equals(d.getInstitutionId()) && "ACTIVE".equals(d.getStatus()))
                .orElseThrow(() -> new ResourceNotFoundException("Active department " + request.departmentId() + " was not found in this institution."));
        String code = request.programCode().trim().toUpperCase(java.util.Locale.ROOT);
        if (programRepository.existsByTenantIdAndInstitutionIdAndProgramCodeAndProgramIdNot(
                principal.tenantId(), institutionId, code, programId)) {
            throw new BusinessRuleViolationException("DUPLICATE_PROGRAM_CODE", "Program code already exists in this institution.");
        }
        int updated = programRepository.updateProfile(principal.tenantId(), programId, version, department.getDepartmentId(),
                code, request.programName().trim(), request.durationYears(), request.effectiveSemestersPerYear(),
                request.degreeLevel(), request.totalCredits(), principal.userAccountId());
        if (updated != 1) throw versionConflict();
        Program saved = programRepository.findByTenantIdAndProgramId(principal.tenantId(), programId).orElseThrow();
        auditLogService.record(AuditEventType.PROGRAM_UPDATED, null, code, "0.0.0.0",
                "Program " + programId + " updated; row version " + version + " -> " + saved.getRowVersion());
        return mapProgram(saved);
    }

    @Transactional
    public void archiveProgram(RbacPrincipal principal, UUID institutionId, UUID programId, String ifMatch) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        Program current = programRepository.findByTenantIdAndProgramId(principal.tenantId(), programId)
                .filter(p -> institutionId.equals(p.getInstitutionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Program " + programId + " was not found"));
        int version = parseIfMatchVersion(ifMatch);
        checkVersion(version, current.getRowVersion());
        if ("ARCHIVED".equals(current.getStatus())) return;
        if (programRepository.archive(principal.tenantId(), programId, version, principal.userAccountId()) != 1) throw versionConflict();
        auditLogService.record(AuditEventType.PROGRAM_ARCHIVED, null, programId.toString(), "0.0.0.0",
                "Program " + programId + " archived.");
    }

    @Transactional
    public SchoolClassResponse updateSchoolClass(RbacPrincipal principal, UUID institutionId, UUID classId,
            String ifMatch, CreateSchoolClassRequest request) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        SchoolClass current = schoolClassRepository.findByTenantIdAndClassId(principal.tenantId(), classId)
                .filter(sc -> institutionId.equals(sc.getInstitutionId()))
                .orElseThrow(() -> new ResourceNotFoundException("School class " + classId + " was not found"));
        int version = parseIfMatchVersion(ifMatch);
        checkVersion(version, current.getRowVersion());
        if ("ARCHIVED".equals(current.getStatus())) throw new BusinessRuleViolationException("CLASS_ARCHIVED", "Archived classes cannot be edited.");
        String name = request.className().trim();
        if (schoolClassRepository.existsByTenantIdAndInstitutionIdAndClassNameIgnoreCaseAndClassIdNot(
                principal.tenantId(), institutionId, name, classId)) {
            throw new BusinessRuleViolationException("DUPLICATE_CLASS_NAME", "Class name already exists in this school.");
        }
        int updated = schoolClassRepository.updateProfile(principal.tenantId(), classId, version, name,
                request.displayOrder(), current.isStudentLoginEnabled(), principal.userAccountId());
        if (updated != 1) throw versionConflict();
        SchoolClass saved = schoolClassRepository.findByTenantIdAndClassId(principal.tenantId(), classId).orElseThrow();
        auditLogService.record(AuditEventType.SCHOOL_CLASS_UPDATED, null, name, "0.0.0.0",
                "School class " + classId + " updated; row version " + version + " -> " + saved.getRowVersion());
        return new SchoolClassResponse(saved.getClassId(), saved.getInstitutionId(), saved.getClassName(),
                saved.getDisplayOrder(), saved.isStudentLoginEnabled(), saved.getStatus(), saved.getRowVersion() == null ? 1 : saved.getRowVersion());
    }

    @Transactional
    public void archiveSchoolClass(RbacPrincipal principal, UUID institutionId, UUID classId, String ifMatch) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        SchoolClass current = schoolClassRepository.findByTenantIdAndClassId(principal.tenantId(), classId)
                .filter(sc -> institutionId.equals(sc.getInstitutionId()))
                .orElseThrow(() -> new ResourceNotFoundException("School class " + classId + " was not found"));
        int version = parseIfMatchVersion(ifMatch);
        checkVersion(version, current.getRowVersion());
        if ("ARCHIVED".equals(current.getStatus())) return;
        if (sectionRepository.existsByTenantIdAndClassIdAndStatus(principal.tenantId(), classId, "ACTIVE")) {
            throw new BusinessRuleViolationException("CLASS_HAS_ACTIVE_SECTIONS", "Archive active sections before archiving this class.");
        }
        if (schoolClassRepository.archive(principal.tenantId(), classId, version, principal.userAccountId()) != 1) throw versionConflict();
        auditLogService.record(AuditEventType.SCHOOL_CLASS_ARCHIVED, null, classId.toString(), "0.0.0.0",
                "School class " + classId + " archived.");
    }

    @Transactional
    public SectionResponse updateSection(RbacPrincipal principal, UUID institutionId, UUID sectionId,
            String ifMatch, UpdateSectionRequest request) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        Section current = sectionRepository.findByTenantIdAndSectionId(principal.tenantId(), sectionId)
                .filter(s -> institutionId.equals(s.getInstitutionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Section " + sectionId + " was not found"));
        int version = parseIfMatchVersion(ifMatch);
        checkVersion(version, current.getRowVersion());
        if ("ARCHIVED".equals(current.getStatus())) throw new BusinessRuleViolationException("SECTION_ARCHIVED", "Archived sections cannot be edited.");
        boolean hasSemester = request.semesterId() != null;
        boolean hasClass = request.classId() != null;
        if (hasSemester == hasClass) throw new BusinessRuleViolationException("INVALID_SECTION_PARENT", "Section must belong to exactly one semester or school class.");
        // Check only: the year must be usable here before the section is pointed at it.
        requireUsableSession(principal.tenantId(), institutionId, request.academicSessionId());
        if (hasSemester) {
            Semester semester = semesterRepository.findByTenantIdAndSemesterId(principal.tenantId(), request.semesterId())
                    .filter(s -> institutionId.equals(s.getInstitutionId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Semester was not found in this institution."));
            if (!"COLLEGE".equalsIgnoreCase(currentInstitutionType(institutionId, principal.tenantId()))) {
                throw new BusinessRuleViolationException("INVALID_SECTION_PARENT", "Only colleges can use semester sections.");
            }
            if (sectionRepository.existsByTenantIdAndAcademicSessionIdAndSemesterIdAndSectionNameAndSectionIdNot(
                    principal.tenantId(), request.academicSessionId(), request.semesterId(), request.sectionName().trim(), sectionId)) {
                throw new BusinessRuleViolationException("DUPLICATE_SECTION_NAME", "Section name already exists for this semester and session.");
            }
        } else {
            schoolClassRepository.findByTenantIdAndClassId(principal.tenantId(), request.classId())
                    .filter(sc -> institutionId.equals(sc.getInstitutionId()))
                    .orElseThrow(() -> new ResourceNotFoundException("School class was not found in this institution."));
            if (!"SCHOOL".equalsIgnoreCase(currentInstitutionType(institutionId, principal.tenantId()))) {
                throw new BusinessRuleViolationException("INVALID_SECTION_PARENT", "Only schools can use class sections.");
            }
            if (sectionRepository.existsByTenantIdAndAcademicSessionIdAndClassIdAndSectionNameAndSectionIdNot(
                    principal.tenantId(), request.academicSessionId(), request.classId(), request.sectionName().trim(), sectionId)) {
                throw new BusinessRuleViolationException("DUPLICATE_SECTION_NAME", "Section name already exists for this class and session.");
            }
        }
        int updated = sectionRepository.updateProfile(principal.tenantId(), sectionId, version, request.academicSessionId(),
                request.semesterId(), request.classId(), request.sectionName().trim(), request.capacity(), principal.userAccountId());
        if (updated != 1) throw versionConflict();
        Section saved = sectionRepository.findByTenantIdAndSectionId(principal.tenantId(), sectionId).orElseThrow();
        auditLogService.record(AuditEventType.SECTION_UPDATED, null, saved.getSectionName(), "0.0.0.0",
                "Section " + sectionId + " updated; row version " + version + " -> " + saved.getRowVersion());
        return mapSection(saved, currentMentors(principal.tenantId(), List.of(saved)));
    }

    @Transactional
    public void archiveSection(RbacPrincipal principal, UUID institutionId, UUID sectionId, String ifMatch) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        Section current = sectionRepository.findByTenantIdAndSectionId(principal.tenantId(), sectionId)
                .filter(s -> institutionId.equals(s.getInstitutionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Section " + sectionId + " was not found"));
        int version = parseIfMatchVersion(ifMatch);
        checkVersion(version, current.getRowVersion());
        if ("ARCHIVED".equals(current.getStatus())) return;
        if (sectionRepository.archive(principal.tenantId(), sectionId, version, principal.userAccountId()) != 1) throw versionConflict();
        auditLogService.record(AuditEventType.SECTION_ARCHIVED, null, sectionId.toString(), "0.0.0.0",
                "Section " + sectionId + " archived.");
    }

    /**
     * WHAT: takes a subject out of a class for one year (deletes the course offering).
     * HOW: same permission as adding it (STRUCTURE_MANAGE) and an If-Match version check. The table has no status column,
     * so this is a real delete; the database refuses it (ON DELETE RESTRICT) once exams, marks, teacher allocations,
     * homework or study material use the offering, and that refusal becomes a plain 409 OFFERING_IN_USE.
     * WHY: a subject added to the wrong class by mistake must be correctable, but never once real work depends on it.
     */
    @Transactional
    public void removeCourseOffering(RbacPrincipal principal, UUID institutionId, UUID courseOfferingId, String ifMatch) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        CourseOffering current = courseOfferingRepository.findByTenantIdAndCourseOfferingId(principal.tenantId(), courseOfferingId)
                .filter(co -> institutionId.equals(co.getInstitutionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Course offering " + courseOfferingId + " was not found"));
        int version = parseIfMatchVersion(ifMatch);
        checkVersion(version, current.getRowVersion());
        int removed;
        try {
            removed = courseOfferingRepository.deleteVersioned(principal.tenantId(), institutionId, courseOfferingId, version);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new BusinessRuleViolationException("OFFERING_IN_USE",
                    "This subject is already used in this class (exams, marks, teachers, homework or study material), so it can't be removed.");
        }
        if (removed != 1) throw versionConflict();
        auditLogService.record(AuditEventType.COURSE_OFFERING_REMOVED, null, courseOfferingId.toString(), "0.0.0.0",
                "Course offering " + courseOfferingId + " removed (subject " + current.getSubjectId() + ", class " + current.getClassId() + ").");
    }

    private int parseIfMatchVersion(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) throw new BusinessRuleViolationException("IF_MATCH_REQUIRED", "This record may have changed since you opened it. Reload the page and try the change again.");
        String value = ifMatch.trim();
        if (value.startsWith("W/")) value = value.substring(2).trim();
        value = value.replace("\"", "");
        try {
            int parsed = Integer.parseInt(value);
            if (parsed < 1) throw new NumberFormatException();
            return parsed;
        } catch (NumberFormatException ex) {
            throw new BusinessRuleViolationException("IF_MATCH_REQUIRED", "This record could not be saved because its version could not be read. Reload the page and try again.");
        }
    }

    private void checkVersion(int expected, Integer actual) {
        if (actual == null || expected != actual) throw versionConflict();
    }

    private BusinessRuleViolationException versionConflict() {
        return new BusinessRuleViolationException("VERSION_CONFLICT", "Record was changed by another user. Reload and retry with the latest ETag.");
    }

    private String currentInstitutionType(UUID institutionId, UUID tenantId) {
        return institutionRepository.findById(new InstitutionId(tenantId, institutionId))
                .map(Institution::getInstitutionType)
                .orElse("");
    }

    @Transactional
    public ProgramYearResponse createProgramYear(RbacPrincipal principal, UUID institutionId, UUID programId, CreateProgramYearRequest request) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);

        Program program = programRepository.findByTenantIdAndProgramId(principal.tenantId(), programId)
                .orElseThrow(() -> new ResourceNotFoundException("Program " + programId + " was not found"));

        if (!institutionId.equals(program.getInstitutionId())) {
            throw new BusinessRuleViolationException("PROGRAM_NOT_IN_INSTITUTION", "Program does not belong to this institution.");
        }

        if (request.yearNumber() > program.getDurationYears()) {
            throw new BusinessRuleViolationException("INVALID_YEAR_NUMBER", "yearNumber cannot exceed program duration of " + program.getDurationYears() + " years.");
        }

        if (programYearRepository != null && programYearRepository.existsByTenantIdAndProgramIdAndYearNumber(principal.tenantId(), programId, request.yearNumber())) {
            throw new BusinessRuleViolationException("DUPLICATE_PROGRAM_YEAR", "Year " + request.yearNumber() + " already exists for this program.");
        }

        UUID yearId = UUID.randomUUID();
        ProgramYear py = ProgramYear.builder()
                .programYearId(yearId)
                .tenantId(principal.tenantId())
                .institutionId(institutionId)
                .programId(programId)
                .yearNumber(request.yearNumber())
                .label(request.label().trim())
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build();

        if (programYearRepository != null) {
            py = programYearRepository.save(py);
        }

        auditLogService.record(
                AuditEventType.PROGRAM_YEAR_CREATED,
                null,
                py.getLabel(),
                "0.0.0.0",
                "ProgramYear '" + py.getLabel() + "' (" + yearId + ") created for program " + programId);

        return new ProgramYearResponse(py.getProgramYearId(), py.getInstitutionId(), py.getProgramId(), py.getYearNumber(), py.getLabel());
    }

    @Transactional(readOnly = true)
    public List<ProgramYearResponse> listProgramYears(RbacPrincipal principal, UUID institutionId, UUID programId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        if (programYearRepository == null) return List.of();
        return programYearRepository.findByTenantIdAndProgramIdOrderByYearNumberAsc(principal.tenantId(), programId)
                .stream()
                .map(py -> new ProgramYearResponse(py.getProgramYearId(), py.getInstitutionId(), py.getProgramId(), py.getYearNumber(), py.getLabel()))
                .toList();
    }

    @Transactional
    public SemesterResponse createSemester(RbacPrincipal principal, UUID institutionId, UUID programYearId, CreateSemesterRequest request) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);

        ProgramYear py = programYearRepository != null
                ? programYearRepository.findByTenantIdAndProgramYearId(principal.tenantId(), programYearId)
                        .orElseThrow(() -> new ResourceNotFoundException("ProgramYear " + programYearId + " was not found"))
                : null;

        if (py != null && !institutionId.equals(py.getInstitutionId())) {
            throw new BusinessRuleViolationException("PROGRAM_YEAR_NOT_IN_INSTITUTION", "Program year does not belong to this institution.");
        }
        if (request.endDate().isBefore(request.startDate())) {
            throw new BusinessRuleViolationException("INVALID_DATE_RANGE", "endDate must be on or after startDate for semester.");
        }
        if (programYearRepository != null && semesterRepository != null && semesterRepository.existsByTenantIdAndProgramYearIdAndSemesterNumber(principal.tenantId(), programYearId, request.semesterNumber())) {
            throw new BusinessRuleViolationException("DUPLICATE_SEMESTER_NUMBER", "Semester " + request.semesterNumber() + " already exists for this program year.");
        }
        if (semesterRepository != null && semesterRepository.existsOverlappingInstitutionTerm(principal.tenantId(), institutionId, request.startDate(), request.endDate())) {
            throw new BusinessRuleViolationException("SEMESTER_DATE_OVERLAP", "Semester dates overlap another term in this institution.");
        }

        UUID semId = UUID.randomUUID();
        Semester semester = Semester.builder()
                .semesterId(semId)
                .tenantId(principal.tenantId())
                .institutionId(institutionId)
                .programYearId(programYearId)
                .semesterNumber(request.semesterNumber())
                .label(request.label().trim())
                .startDate(request.startDate())
                .endDate(request.endDate())
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build();

        if (semesterRepository != null) {
            semester = semesterRepository.save(semester);
        }

        auditLogService.record(
                AuditEventType.SEMESTER_CREATED,
                null,
                semester.getLabel(),
                "0.0.0.0",
                "Semester '" + semester.getLabel() + "' (" + semId + ") created for programYear " + programYearId);

        return new SemesterResponse(semester.getSemesterId(), semester.getInstitutionId(), semester.getProgramYearId(), semester.getSemesterNumber(), semester.getLabel(), semester.getStartDate(), semester.getEndDate());
    }

    @Transactional(readOnly = true)
    public List<SemesterResponse> listSemesters(RbacPrincipal principal, UUID institutionId, UUID programYearId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        if (semesterRepository == null) return List.of();
        return semesterRepository.findByTenantIdAndProgramYearIdOrderBySemesterNumberAsc(principal.tenantId(), programYearId)
                .stream()
                .map(s -> new SemesterResponse(s.getSemesterId(), s.getInstitutionId(), s.getProgramYearId(), s.getSemesterNumber(), s.getLabel(), s.getStartDate(), s.getEndDate()))
                .toList();
    }

    @Transactional
    public SchoolClassResponse createSchoolClass(RbacPrincipal principal, UUID institutionId, CreateSchoolClassRequest request) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);

        Institution institution = institutionRepository.findById(new InstitutionId(principal.tenantId(), institutionId))
                .orElseThrow(() -> new ResourceNotFoundException("Institution " + institutionId + " was not found"));

        if (!"SCHOOL".equalsIgnoreCase(institution.getInstitutionType())) {
            throw new BusinessRuleViolationException("COLLEGE_CANNOT_HAVE_CLASSES", "Only school institutions can have school classes.");
        }

        String name = request.className().trim();
        if (schoolClassRepository != null && schoolClassRepository.existsByTenantIdAndInstitutionIdAndClassNameIgnoreCase(principal.tenantId(), institutionId, name)) {
            throw new BusinessRuleViolationException("DUPLICATE_CLASS_NAME", "Class '" + name + "' already exists in this school.");
        }

        UUID classId = UUID.randomUUID();
        SchoolClass sc = SchoolClass.builder()
                .classId(classId)
                .tenantId(principal.tenantId())
                .institutionId(institutionId)
                .institutionType("SCHOOL")
                .className(name)
                .displayOrder(request.displayOrder())
                .studentLoginEnabled(false)
                .status("ACTIVE")
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build();

        if (schoolClassRepository != null) {
            sc = schoolClassRepository.save(sc);
        }

        auditLogService.record(
                AuditEventType.SCHOOL_CLASS_CREATED,
                null,
                name,
                "0.0.0.0",
                "SchoolClass '" + name + "' (" + classId + ") created in school " + institutionId);

        return new SchoolClassResponse(sc.getClassId(), sc.getInstitutionId(), sc.getClassName(), sc.getDisplayOrder(), sc.isStudentLoginEnabled(), sc.getStatus(), sc.getRowVersion() == null ? 1 : sc.getRowVersion());
    }

    @Transactional(readOnly = true)
    public List<SchoolClassResponse> listSchoolClasses(RbacPrincipal principal, UUID institutionId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        if (schoolClassRepository == null) return List.of();
        return schoolClassRepository.findByTenantIdAndInstitutionIdOrderByDisplayOrderAsc(principal.tenantId(), institutionId)
                .stream()
                .map(sc -> new SchoolClassResponse(sc.getClassId(), sc.getInstitutionId(), sc.getClassName(), sc.getDisplayOrder(), sc.isStudentLoginEnabled(), sc.getStatus(), sc.getRowVersion() == null ? 1 : sc.getRowVersion()))
                .toList();
    }

    @Transactional
    public SectionResponse createSection(RbacPrincipal principal, UUID institutionId, CreateSectionRequest request) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);

        boolean hasSem = request.semesterId() != null;
        boolean hasClass = request.classId() != null;
        if ((hasSem && hasClass) || (!hasSem && !hasClass)) {
            throw new BusinessRuleViolationException("INVALID_SECTION_PARENT", "Section must belong to either a semester or a school class, not both and not neither.");
        }

        String name = request.sectionName().trim();
        if (sectionRepository != null) {
            if (hasSem && sectionRepository.existsByTenantIdAndAcademicSessionIdAndSemesterIdAndSectionName(principal.tenantId(), request.academicSessionId(), request.semesterId(), name)) {
                throw new BusinessRuleViolationException("DUPLICATE_SECTION_NAME", "Section '" + name + "' already exists for this semester in this session.");
            }
            if (hasClass && sectionRepository.existsByTenantIdAndAcademicSessionIdAndClassIdAndSectionName(principal.tenantId(), request.academicSessionId(), request.classId(), name)) {
                throw new BusinessRuleViolationException("DUPLICATE_SECTION_NAME", "Section '" + name + "' already exists for this class in this session.");
            }
        }

        UUID secId = UUID.randomUUID();
        Section sec = Section.builder()
                .sectionId(secId)
                .tenantId(principal.tenantId())
                .institutionId(institutionId)
                .academicSessionId(request.academicSessionId())
                .semesterId(request.semesterId())
                .classId(request.classId())
                .sectionName(name)
                .capacity(request.capacity())
                .classTeacherUserId(request.classTeacherUserId())
                .status("ACTIVE")
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build();

        if (sectionRepository != null) {
            sec = sectionRepository.save(sec);
        }

        auditLogService.record(
                AuditEventType.SECTION_CREATED,
                null,
                name,
                "0.0.0.0",
                "Section '" + name + "' (" + secId + ") created in institution " + institutionId);

        return new SectionResponse(sec.getSectionId(), sec.getInstitutionId(), sec.getAcademicSessionId(), sec.getSemesterId(), sec.getClassId(), sec.getSectionName(), sec.getStatus(), sec.getCapacity(), sec.getClassTeacherUserId(), sec.getRowVersion() == null ? 1 : sec.getRowVersion());
    }

    @Transactional(readOnly = true)
    public List<SectionResponse> listSections(RbacPrincipal principal, UUID institutionId, UUID academicSessionId, UUID semesterId, UUID classId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        if (sectionRepository == null) return List.of();

        List<Section> list;
        if (semesterId != null) {
            list = sectionRepository.findByTenantIdAndInstitutionIdAndSemesterId(principal.tenantId(), institutionId, semesterId);
        } else if (classId != null) {
            list = sectionRepository.findByTenantIdAndInstitutionIdAndClassId(principal.tenantId(), institutionId, classId);
        } else if (academicSessionId != null) {
            list = sectionRepository.findByTenantIdAndInstitutionIdAndAcademicSessionId(principal.tenantId(), institutionId, academicSessionId);
        } else {
            list = sectionRepository.findByTenantIdAndInstitutionId(principal.tenantId(), institutionId);
        }

        Map<UUID, Mentor> mentors = currentMentors(principal.tenantId(), list);
        return list.stream()
                .map(s -> mapSection(s, mentors))
                .toList();
    }

    @Transactional
    public SubjectResponse createSubject(RbacPrincipal principal, UUID institutionId, CreateSubjectRequest request) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);

        String code = request.subjectCode().trim().toUpperCase();
        if (subjectRepository != null && subjectRepository.existsByTenantIdAndInstitutionIdAndSubjectCode(principal.tenantId(), institutionId, code)) {
            throw new BusinessRuleViolationException("DUPLICATE_SUBJECT_CODE", "Subject code '" + code + "' already exists in this institution.");
        }

        // The code can differ (the form suggests MATH2 for a second Mathematics), so the NAME is checked as well.
        if (subjectRepository != null && subjectRepository.existsByTenantIdAndInstitutionIdAndSubjectNameIgnoreCaseAndStatus(
                principal.tenantId(), institutionId, request.subjectName().trim(), "ACTIVE")) {
            throw new BusinessRuleViolationException("DUPLICATE_SUBJECT_NAME",
                    "A subject named '" + request.subjectName().trim() + "' already exists in this institution.");
        }

        UUID subjId = UUID.randomUUID();
        Subject subj = Subject.builder()
                .subjectId(subjId)
                .tenantId(principal.tenantId())
                .institutionId(institutionId)
                .subjectCode(code)
                .subjectName(request.subjectName().trim())
                .credits(request.credits())
                .isElective(request.effectiveIsElective())
                .category(request.effectiveCategory())
                .status("ACTIVE")
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build();

        if (subjectRepository != null) {
            subj = subjectRepository.save(subj);
        }

        auditLogService.record(
                AuditEventType.SUBJECT_CREATED,
                null,
                code,
                "0.0.0.0",
                "Subject '" + code + "' (" + subjId + ") created in institution " + institutionId);

        return toSubjectResponse(subj);
    }

    @Transactional(readOnly = true)
    public List<SubjectResponse> listSubjects(RbacPrincipal principal, UUID institutionId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        if (subjectRepository == null) return List.of();
        return subjectRepository.findByTenantIdAndInstitutionId(principal.tenantId(), institutionId)
                .stream()
                .map(StructureService::toSubjectResponse)
                .toList();
    }

    /**
     * WHAT: edit a subject's code, name, category and credits (D5 updateSubject).
     * HOW: STRUCTURE_MANAGE, If-Match row version, the same checks as create; a code or name another subject already
     * uses is a 409 keyed to that field. Archived subjects must be restored before they can be edited.
     * WHY: a typo in a subject must be fixable without deleting it; offerings, marks and timetable read it by id.
     */
    @Transactional
    public SubjectResponse updateSubject(RbacPrincipal principal, UUID institutionId, UUID subjectId,
            String ifMatch, CreateSubjectRequest request) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        Subject current = findSubject(principal, institutionId, subjectId);
        int version = parseIfMatchVersion(ifMatch);
        checkVersion(version, current.getRowVersion());
        if ("ARCHIVED".equals(current.getStatus())) {
            throw new BusinessRuleViolationException("SUBJECT_ARCHIVED", "Archived subjects cannot be edited. Restore the subject first.");
        }
        String code = request.subjectCode().trim().toUpperCase();
        String name = request.subjectName().trim();
        if (subjectRepository.existsByTenantIdAndInstitutionIdAndSubjectCodeAndSubjectIdNot(principal.tenantId(), institutionId, code, subjectId)) {
            throw new BusinessRuleViolationException("DUPLICATE_SUBJECT_CODE",
                    "Subject code '" + code + "' already exists in this institution.", "subjectCode");
        }
        if (subjectRepository.existsByTenantIdAndInstitutionIdAndSubjectNameIgnoreCaseAndStatusAndSubjectIdNot(
                principal.tenantId(), institutionId, name, "ACTIVE", subjectId)) {
            throw new BusinessRuleViolationException("DUPLICATE_SUBJECT_NAME",
                    "A subject named '" + name + "' already exists in this institution.", "subjectName");
        }
        int updated = subjectRepository.updateProfile(principal.tenantId(), institutionId, subjectId, version, code, name,
                request.credits(), request.effectiveCategory(), request.effectiveIsElective(), principal.userAccountId());
        if (updated != 1) throw versionConflict();
        Subject saved = subjectRepository.findByTenantIdAndSubjectId(principal.tenantId(), subjectId).orElseThrow();
        auditLogService.record(AuditEventType.SUBJECT_UPDATED, null, code, "0.0.0.0",
                "Subject " + subjectId + " updated; row version " + version + " -> " + saved.getRowVersion());
        return toSubjectResponse(saved);
    }

    /**
     * WHAT: archive a subject (the screen's "Archive"); there is no hard delete (D4 §11.4).
     * HOW: STRUCTURE_MANAGE + If-Match. Refused with 409 SUBJECT_IN_USE while any class (or semester) still teaches it
     * in a current or ACTIVE academic session, i.e. while an app.course_offering row exists for it in that session.
     * WHY: archiving a subject a class is still being taught would hide it from pickers mid-year; the admin removes
     * it from those classes first. Past years keep their offerings, marks and results untouched.
     */
    @Transactional
    public SubjectResponse archiveSubject(RbacPrincipal principal, UUID institutionId, UUID subjectId, String ifMatch) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        Subject current = findSubject(principal, institutionId, subjectId);
        int version = parseIfMatchVersion(ifMatch);
        checkVersion(version, current.getRowVersion());
        if ("ARCHIVED".equals(current.getStatus())) return toSubjectResponse(current);
        List<String> taughtIn = subjectRepository.findActiveSessionUsage(principal.tenantId(), institutionId, subjectId);
        if (taughtIn != null && !taughtIn.isEmpty()) {
            String shown = String.join(", ", taughtIn.subList(0, Math.min(10, taughtIn.size())))
                    + (taughtIn.size() > 10 ? " and " + (taughtIn.size() - 10) + " more" : "");
            throw new BusinessRuleViolationException("SUBJECT_IN_USE",
                    "This subject is still taught this year in: " + shown
                            + ". Remove it from those classes first, then archive it.");
        }
        Subject saved = changeSubjectStatus(principal, institutionId, subjectId, version, "ARCHIVED");
        auditLogService.record(AuditEventType.SUBJECT_ARCHIVED, null, subjectId.toString(), "0.0.0.0",
                "Subject " + subjectId + " archived.");
        return toSubjectResponse(saved);
    }

    /** Restore an archived subject. Refused if another ACTIVE subject took its name meanwhile (same rule as create). */
    @Transactional
    public SubjectResponse restoreSubject(RbacPrincipal principal, UUID institutionId, UUID subjectId, String ifMatch) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        Subject current = findSubject(principal, institutionId, subjectId);
        int version = parseIfMatchVersion(ifMatch);
        checkVersion(version, current.getRowVersion());
        if ("ACTIVE".equals(current.getStatus())) return toSubjectResponse(current);
        if (subjectRepository.existsByTenantIdAndInstitutionIdAndSubjectNameIgnoreCaseAndStatusAndSubjectIdNot(
                principal.tenantId(), institutionId, current.getSubjectName(), "ACTIVE", subjectId)) {
            throw new BusinessRuleViolationException("DUPLICATE_SUBJECT_NAME",
                    "Another active subject is already named '" + current.getSubjectName()
                            + "'. Rename or archive that subject first.", "subjectName");
        }
        Subject saved = changeSubjectStatus(principal, institutionId, subjectId, version, "ACTIVE");
        auditLogService.record(AuditEventType.SUBJECT_RESTORED, null, subjectId.toString(), "0.0.0.0",
                "Subject " + subjectId + " restored.");
        return toSubjectResponse(saved);
    }

    private Subject findSubject(RbacPrincipal principal, UUID institutionId, UUID subjectId) {
        if (subjectRepository == null) throw new ResourceNotFoundException("Subject " + subjectId + " was not found");
        return subjectRepository.findByTenantIdAndSubjectId(principal.tenantId(), subjectId)
                .filter(s -> institutionId.equals(s.getInstitutionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Subject " + subjectId + " was not found"));
    }

    private Subject changeSubjectStatus(RbacPrincipal principal, UUID institutionId, UUID subjectId, int version, String status) {
        if (subjectRepository.updateStatus(principal.tenantId(), institutionId, subjectId, version, status,
                principal.userAccountId()) != 1) throw versionConflict();
        return subjectRepository.findByTenantIdAndSubjectId(principal.tenantId(), subjectId).orElseThrow();
    }

    private static SubjectResponse toSubjectResponse(Subject s) {
        return new SubjectResponse(s.getSubjectId(), s.getInstitutionId(), s.getSubjectCode(), s.getSubjectName(),
                s.getCredits(), s.isElective(), s.getCategory(), s.getStatus(),
                s.getRowVersion() == null ? 1 : s.getRowVersion());
    }

    @Transactional
    public CourseOfferingResponse createCourseOffering(RbacPrincipal principal, UUID institutionId, CreateCourseOfferingRequest request) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);

        boolean hasSem = request.semesterId() != null;
        boolean hasClass = request.classId() != null;
        if ((hasSem && hasClass) || (!hasSem && !hasClass)) {
            throw new BusinessRuleViolationException("INVALID_OFFERING_PARENT", "Course offering must specify either semesterId or classId, not both and not neither.");
        }

        if (courseOfferingRepository != null) {
            if (hasSem && courseOfferingRepository.existsByTenantIdAndSubjectIdAndAcademicSessionIdAndSemesterId(principal.tenantId(), request.subjectId(), request.academicSessionId(), request.semesterId())) {
                throw new BusinessRuleViolationException("DUPLICATE_COURSE_OFFERING", "Course offering already exists for this subject and semester in this session.");
            }
            if (hasClass && courseOfferingRepository.existsByTenantIdAndSubjectIdAndAcademicSessionIdAndClassId(principal.tenantId(), request.subjectId(), request.academicSessionId(), request.classId())) {
                throw new BusinessRuleViolationException("DUPLICATE_COURSE_OFFERING", "Course offering already exists for this subject and class in this session.");
            }
        }

        UUID offId = UUID.randomUUID();
        CourseOffering co = CourseOffering.builder()
                .courseOfferingId(offId)
                .tenantId(principal.tenantId())
                .institutionId(institutionId)
                .subjectId(request.subjectId())
                .academicSessionId(request.academicSessionId())
                .semesterId(request.semesterId())
                .classId(request.classId())
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build();

        if (courseOfferingRepository != null) {
            co = courseOfferingRepository.save(co);
        }

        auditLogService.record(
                AuditEventType.COURSE_OFFERING_CREATED,
                null,
                request.subjectId().toString(),
                "0.0.0.0",
                "CourseOffering (" + offId + ") created in institution " + institutionId);

        return new CourseOfferingResponse(co.getCourseOfferingId(), co.getInstitutionId(), co.getSubjectId(), co.getAcademicSessionId(), co.getSemesterId(), co.getClassId(), co.getRowVersion() == null ? 1 : co.getRowVersion());
    }

    @Transactional(readOnly = true)
    public List<CourseOfferingResponse> listCourseOfferings(RbacPrincipal principal, UUID institutionId, UUID academicSessionId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        if (courseOfferingRepository == null) return List.of();

        List<CourseOffering> list = academicSessionId != null
                ? courseOfferingRepository.findByTenantIdAndInstitutionIdAndAcademicSessionId(principal.tenantId(), institutionId, academicSessionId)
                : courseOfferingRepository.findByTenantIdAndInstitutionId(principal.tenantId(), institutionId);

        return list.stream()
                .map(co -> new CourseOfferingResponse(co.getCourseOfferingId(), co.getInstitutionId(), co.getSubjectId(), co.getAcademicSessionId(), co.getSemesterId(), co.getClassId(), co.getRowVersion() == null ? 1 : co.getRowVersion()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AcademicSessionResponse> listAcademicSessions(RbacPrincipal principal, UUID institutionId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        if (academicSessionRepository == null) return List.of();

        List<AcademicSession> sessions = academicSessionRepository.findByTenantIdAndInstitutionIdOrderByAcademicYearDesc(principal.tenantId(), institutionId);
        return sessions.stream()
                .map(s -> new AcademicSessionResponse(
                        s.getAcademicSessionId(),
                        s.getTenantId(),
                        s.getInstitutionId(),
                        s.getSessionLabel(),
                        s.getStartDate(),
                        s.getEndDate(),
                        s.getAcademicYear(),
                        s.getStatus(),
                        s.getRowVersion(),
                        s.isCurrent()))
                .toList();
    }

    @Transactional
    public AcademicSessionResponse setCurrentAcademicSession(RbacPrincipal principal, UUID institutionId, UUID sessionId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        AcademicSession session = requireUsableSession(principal.tenantId(), institutionId, sessionId);
        if (session.getInstitutionId() == null) {
            // A shared year is current for every institution, so it needs the same tenant-level right as
            // starting or closing it (MasterCalendarService.changeAcademicSessionStatus).
            permissionEvaluatorService.authorize(principal, "CALENDAR_MASTER_SET", RbacScope.tenant(), RbacTarget.NONE);
        }
        academicSessionRepository.clearCurrentInScope(principal.tenantId(), sessionId, principal.userAccountId());
        int updated = academicSessionRepository.setCurrentById(principal.tenantId(), sessionId, principal.userAccountId());
        if (updated < 1) {
            throw new BusinessRuleViolationException("ACADEMIC_SESSION_CURRENT_FAILED", "Academic session could not be made current.");
        }
        return getAcademicSession(principal, institutionId, session.getAcademicSessionId());
    }

    @Transactional(readOnly = true)
    public List<ProgramRuleSetResponse> listProgramRuleSets(RbacPrincipal principal, UUID institutionId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        if (programRuleSetRepository == null) return List.of();

        return programRuleSetRepository.findByIdTenantIdAndInstitutionId(principal.tenantId(), institutionId)
                .stream()
                .map(ProgramRuleSetResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public DepartmentResponse getDepartment(RbacPrincipal principal, UUID institutionId, UUID departmentId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        Department d = departmentRepository.findByTenantIdAndDepartmentId(principal.tenantId(), departmentId)
                .filter(value -> institutionId.equals(value.getInstitutionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Department " + departmentId + " was not found"));
        return mapDepartment(d);
    }

    @Transactional(readOnly = true)
    public ProgramResponse getProgram(RbacPrincipal principal, UUID institutionId, UUID programId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        Program p = programRepository.findByTenantIdAndProgramId(principal.tenantId(), programId)
                .filter(value -> institutionId.equals(value.getInstitutionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Program " + programId + " was not found"));
        return mapProgram(p);
    }

    @Transactional(readOnly = true)
    public SectionResponse getSection(RbacPrincipal principal, UUID institutionId, UUID sectionId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        Section s = sectionRepository.findByTenantIdAndSectionId(principal.tenantId(), sectionId)
                .filter(value -> institutionId.equals(value.getInstitutionId()))
                .orElseThrow(() -> new ResourceNotFoundException("Section " + sectionId + " was not found"));
        return mapSection(s, currentMentors(principal.tenantId(), List.of(s)));
    }

    @Transactional(readOnly = true)
    public AcademicSessionResponse getAcademicSession(RbacPrincipal principal, UUID institutionId, UUID sessionId) {
        permissionEvaluatorService.authorize(principal, "STRUCTURE_MANAGE", structureScope(principal, institutionId), RbacTarget.NONE);
        AcademicSession s = requireUsableSession(principal.tenantId(), institutionId, sessionId);
        return new AcademicSessionResponse(s.getAcademicSessionId(), s.getTenantId(), s.getInstitutionId(),
                s.getSessionLabel(), s.getStartDate(), s.getEndDate(), s.getAcademicYear(), s.getStatus(), s.getRowVersion(), s.isCurrent());
    }

    private record Mentor(UUID staffAssignmentId, String name) {}

    private SectionResponse mapSection(Section s, Map<UUID, Mentor> mentors) {
        Mentor mentor = mentors.get(s.getSectionId());
        return new SectionResponse(s.getSectionId(), s.getInstitutionId(), s.getAcademicSessionId(),
                s.getSemesterId(), s.getClassId(), s.getSectionName(), s.getStatus(), s.getCapacity(),
                s.getClassTeacherUserId(), s.getRowVersion() == null ? 1 : s.getRowVersion(),
                mentor == null ? null : mentor.staffAssignmentId(), mentor == null ? null : mentor.name());
    }

    /**
     * Current mentor per college (semester) section, in one query. School sections are never looked up.
     * A row ended today still counts, so the open-ended (or latest) row is ordered first and wins.
     */
    private Map<UUID, Mentor> currentMentors(UUID tenantId, List<Section> sections) {
        List<UUID> ids = sections.stream().filter(s -> s.getSemesterId() != null).map(Section::getSectionId).toList();
        Map<UUID, Mentor> mentors = new HashMap<>();
        if (jdbc == null || ids.isEmpty()) return mentors;
        jdbc.query("SELECT m.section_id, m.staff_assignment_id, p.full_name FROM app.mentor_assignment m "
                + "JOIN app.staff_assignment a ON a.tenant_id = m.tenant_id AND a.staff_assignment_id = m.staff_assignment_id "
                + "JOIN app.staff_profile p ON p.tenant_id = a.tenant_id AND p.staff_profile_id = a.staff_profile_id "
                + "WHERE m.tenant_id = ? AND m.effective_from <= CURRENT_DATE "
                + "AND (m.effective_to IS NULL OR m.effective_to >= CURRENT_DATE) "
                + "AND m.section_id IN (" + placeholders(ids.size()) + ") "
                + "ORDER BY m.effective_to DESC NULLS FIRST, m.effective_from DESC, m.created_at DESC",
                rs -> {
                    mentors.putIfAbsent(rs.getObject("section_id", UUID.class),
                            new Mentor(rs.getObject("staff_assignment_id", UUID.class), rs.getString("full_name")));
                }, params(tenantId, ids));
        return mentors;
    }

    /** HOD full name keyed by staff assignment id; only ACTIVE assignments are returned. */
    private Map<UUID, String> hodNames(UUID tenantId, List<Department> departments) {
        List<UUID> ids = departments.stream().map(Department::getHodStaffAssignmentId)
                .filter(Objects::nonNull).distinct().toList();
        Map<UUID, String> names = new HashMap<>();
        if (jdbc == null || ids.isEmpty()) return names;
        jdbc.query("SELECT a.staff_assignment_id, p.full_name FROM app.staff_assignment a "
                + "JOIN app.staff_profile p ON p.tenant_id = a.tenant_id AND p.staff_profile_id = a.staff_profile_id "
                + "WHERE a.tenant_id = ? AND a.status = 'ACTIVE' AND a.staff_assignment_id IN (" + placeholders(ids.size()) + ")",
                rs -> {
                    names.put(rs.getObject("staff_assignment_id", UUID.class), rs.getString("full_name"));
                }, params(tenantId, ids));
        return names;
    }

    private static String placeholders(int count) {
        return String.join(",", Collections.nCopies(count, "?"));
    }

    private static Object[] params(UUID tenantId, List<UUID> ids) {
        List<Object> params = new ArrayList<>();
        params.add(tenantId);
        params.addAll(ids);
        return params.toArray();
    }

    private DepartmentResponse mapDepartment(Department d) {
        return mapDepartment(d, hodNames(d.getTenantId(), List.of(d)));
    }

    private DepartmentResponse mapDepartment(Department d, Map<UUID, String> hodNames) {
        return new DepartmentResponse(
                d.getDepartmentId(),
                d.getInstitutionId(),
                d.getDepartmentCode(),
                d.getDepartmentName(),
                d.getHodStaffAssignmentId(),
                d.getStatus(),
                departmentRepository.countActiveFaculty(d.getTenantId(), d.getDepartmentId()),
                departmentRepository.countCurrentStudents(d.getTenantId(), d.getDepartmentId()),
                d.getRowVersion() == null ? 1 : d.getRowVersion(),
                d.getHodStaffAssignmentId() == null ? null : hodNames.get(d.getHodStaffAssignmentId()));
    }

    private ProgramResponse mapProgram(Program p) {
        return new ProgramResponse(
                p.getProgramId(),
                p.getInstitutionId(),
                p.getDepartmentId(),
                p.getProgramCode(),
                p.getProgramName(),
                p.getDurationYears(),
                p.getSemestersPerYear(),
                p.getStatus(),
                p.getDegreeLevel(),
                p.getTotalCredits(),
                p.getCurriculumVersion(),
                p.getRowVersion() == null ? 1 : p.getRowVersion());
    }

    /**
     * A-05: STRUCTURE_MANAGE is checked at the scope D3 gives the caller's active role - the
     * Registrar (and other university-level holders) at the university, a College/School Admin or
     * Principal at the target institution. Falls back to the institution scope only if the
     * evaluator gives none.
     */
    /**
     * An academic year this institution may use: its own, or one shared by the whole tenant (institution_id is
     * null, the usual case for a standalone school). Another institution's year is refused.
     */
    private AcademicSession requireUsableSession(UUID tenantId, UUID institutionId, UUID sessionId) {
        return academicSessionRepository.findByTenantIdAndAcademicSessionId(tenantId, sessionId)
                .filter(s -> s.getInstitutionId() == null || institutionId.equals(s.getInstitutionId()))
                .orElseThrow(() -> new ApiException(org.springframework.http.HttpStatus.NOT_FOUND, "REFERENCE_NOT_FOUND",
                        "This academic year does not belong to this institution. Choose another academic year."));
    }

    private RbacScope structureScope(RbacPrincipal principal, UUID institutionId) {
        return java.util.Objects.requireNonNullElse(
                permissionEvaluatorService.targetScope(principal, institutionId, null),
                RbacScope.institution(institutionId));
    }
}
