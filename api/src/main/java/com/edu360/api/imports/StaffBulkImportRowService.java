package com.edu360.api.imports;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.math.BigDecimal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.institution.StaffOnboardingChecklistService;
import com.edu360.api.institution.StaffOnboardingResponse;
import com.edu360.api.institution.StaffOnboardingService;
import com.edu360.api.institution.StaffProfileRequest;
import com.edu360.api.rbac.RoleAssignmentService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.dto.AssignRoleRequest;
import com.edu360.api.rbac.RbacPrincipal;

/** Atomic staff row worker. Account, profile, role, academic allocations and checklist share one transaction. */
@Service
public class StaffBulkImportRowService {
    private static final java.util.Set<String> TEACHING_ROLES = java.util.Set.of("CLASS_TEACHER", "SUBJECT_TEACHER",
            "HEAD_OF_DEPARTMENT", "PROFESSOR", "ASSOCIATE_PROFESSOR", "ASSISTANT_PROFESSOR");

    private final StaffOnboardingService onboarding;
    private final StaffOnboardingChecklistService checklist;
    private final RoleAssignmentService roleAssignments;
    private final JdbcTemplate jdbc;

    public StaffBulkImportRowService(StaffOnboardingService onboarding,
            StaffOnboardingChecklistService checklist, RoleAssignmentService roleAssignments, JdbcTemplate jdbc) {
        this.onboarding = onboarding; this.checklist = checklist; this.roleAssignments = roleAssignments; this.jdbc = jdbc;
    }

    public record Row(String fullName, String email, String mobile, String roleCode, String subjects,
            String classes, String department, LocalDate joiningDate, String employmentType,
            String qualification, String experienceYears, String academicYear, StaffImportDetails details) {
        public Row(String fullName, String email, String mobile, String roleCode, String subjects,
                String classes, String department, LocalDate joiningDate, String employmentType,
                String qualification, String experienceYears, String academicYear) {
            this(fullName,email,mobile,roleCode,subjects,classes,department,joiningDate,employmentType,
                    qualification,experienceYears,academicYear,null);
        }
        public Row(String fullName, String email, String mobile, String roleCode, String subjects,
                String classes, String department, LocalDate joiningDate, String employmentType,
                String qualification, String experienceYears) {
            this(fullName,email,mobile,roleCode,subjects,classes,department,joiningDate,employmentType,
                    qualification,experienceYears,null,null);
        }
    }
    public record Created(UUID staffProfileId, String fullName, String email, String roleCode,
            String temporaryPassword) {}

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Created create(RbacPrincipal actor, UUID institutionId, Row row) {
        if (actor == null || institutionId == null) throw new BusinessRuleViolationException(
                "STAFF_IMPORT_CONTEXT_REQUIRED", "Choose an institution and sign in again before importing staff.");
        // Serialize institution-level leadership checks so concurrent row imports cannot create two Principals.
        jdbc.queryForObject("select institution_id from app.institution where tenant_id=? and institution_id=? for update",
                UUID.class, actor.tenantId(), institutionId);
        boolean college = jdbc.queryForObject(
                "select upper(institution_type)='COLLEGE' from app.institution where tenant_id=? and institution_id=?",
                Boolean.class, actor.tenantId(), institutionId);
        if ("HEAD_OF_DEPARTMENT".equals(row.roleCode()) && !college)
            throw new BusinessRuleViolationException("HOD_COLLEGE_ONLY", "HOD can only be assigned in a college. Change the role or choose a college.");
        if ("HEAD_OF_DEPARTMENT".equals(row.roleCode()) && (row.department()==null || row.department().isBlank()))
            throw new BusinessRuleViolationException("HOD_DEPARTMENT_REQUIRED", "Choose the department for this HOD in the CSV row.");
        assertActorMayAssign(actor, institutionId, row.roleCode());
        if (("SCHOOL_PRINCIPAL".equals(row.roleCode()) || "PRINCIPAL_COLLEGE".equals(row.roleCode()))
                && Boolean.TRUE.equals(jdbc.queryForObject("""
                    select exists(select 1 from app.user_role_assignment ura
                    join app.role_definition rd on rd.tenant_id=ura.tenant_id and rd.role_definition_id=ura.role_definition_id
                    where ura.tenant_id=? and ura.institution_id=? and ura.status='ACTIVE'
                      and rd.role_code in ('SCHOOL_PRINCIPAL','PRINCIPAL_COLLEGE'))
                    """, Boolean.class, actor.tenantId(), institutionId)))
            throw new BusinessRuleViolationException("PRINCIPAL_ALREADY_ASSIGNED",
                    "This institution already has a Principal. End the current Principal assignment before adding another.");

        UUID departmentId = null;
        if (row.department() != null && !row.department().isBlank()) {
            List<UUID> ids = jdbc.query("select department_id from app.department where tenant_id=? and institution_id=? and lower(department_name)=lower(?) and status='ACTIVE'",
                    (rs,n)->rs.getObject(1,UUID.class), actor.tenantId(), institutionId, row.department().trim());
            if (ids.size()!=1) throw new BusinessRuleViolationException("DEPARTMENT_NOT_FOUND",
                    "The department name was not found uniquely. Add or correct it in Setup > Academic structure, then upload again.");
            departmentId=ids.get(0);
        }
        boolean hod = "HEAD_OF_DEPARTMENT".equals(row.roleCode());
        StaffOnboardingResponse created = onboarding.onboard(actor, new StaffProfileRequest(
                null, row.fullName(), null, row.email(), hod ? null : row.roleCode(), null, null, null, null,
                "ACTIVE", null, row.joiningDate(), null), true);
        UUID staffId = created.staff().id();
        jdbc.update("update app.user_account set mobile=? where tenant_id=? and user_account_id=?",
                normalizeMobile(row.mobile()), actor.tenantId(), created.login().userAccountId());
        BigDecimal experience = row.experienceYears()==null || row.experienceYears().isBlank()
                ? null : new BigDecimal(row.experienceYears().trim());
        // The category column is optional (DOC-6). Without a value, the Setup Guide step "Staff categories" went back to
        // "Not done yet" for every imported person. A teaching post is Teaching; any other post is Non-teaching.
        // The admin can still change it on the staff page (for example to Contract).
        String category = TEACHING_ROLES.contains(row.roleCode()) ? "TEACHING" : "NON_TEACHING";
        String chosenCategory = row.details() == null ? null : row.details().categoryCode();
        jdbc.update("update app.staff_profile set employment_type=?,qualification=?,experience_years=?,staff_category=coalesce(?,staff_category,?),updated_by=? where tenant_id=? and staff_profile_id=?",
                row.employmentType().trim().toUpperCase(java.util.Locale.ROOT),
                row.qualification()==null || row.qualification().isBlank()?null:row.qualification().trim(),
                experience, chosenCategory, category, actor.userAccountId(), actor.tenantId(), staffId);
        if (row.details() != null) row.details().save(jdbc, actor.tenantId(), staffId, actor.userAccountId());
        if (hod) {
            roleAssignments.assignRole(actor, created.login().userAccountId(),
                    departmentHodAssignment(institutionId, departmentId));
        }
        UUID staffAssignmentId = jdbc.queryForObject("""
                select staff_assignment_id from app.staff_assignment
                where tenant_id=? and staff_profile_id=? and institution_id=? and status='ACTIVE'
                order by effective_from desc limit 1
                """, UUID.class, actor.tenantId(), staffId, institutionId);
        if (departmentId != null) jdbc.update("update app.staff_assignment set department_id=?, updated_by=? where tenant_id=? and staff_assignment_id=?",
                departmentId, actor.userAccountId(), actor.tenantId(), staffAssignmentId);
        if ("HEAD_OF_DEPARTMENT".equals(row.roleCode())) jdbc.update("""
                update app.department set hod_staff_assignment_id=?,updated_by=?
                where tenant_id=? and institution_id=? and department_id=?
                """, staffAssignmentId, actor.userAccountId(), actor.tenantId(), institutionId, departmentId);

        List<UUID> sections = resolveSections(actor.tenantId(), institutionId, row.classes(), row.academicYear());
        if ("CLASS_TEACHER".equals(row.roleCode())) {
            for (UUID sectionId : sections) jdbc.update("""
                    insert into app.class_teacher_assignment
                    (tenant_id,class_teacher_assignment_id,institution_id,section_id,staff_assignment_id,effective_from,created_by,updated_by)
                    values (?,?,?,?,?,?,?,?)
                    """, actor.tenantId(), UUID.randomUUID(), institutionId, sectionId, staffAssignmentId,
                    row.joiningDate(), actor.userAccountId(), actor.userAccountId());
        }
        List<String> subjects = split(row.subjects());
        if (!subjects.isEmpty() && sections.isEmpty()) throw new BusinessRuleViolationException("SUBJECT_CLASS_REQUIRED",
                "Choose at least one class or section for the listed subjects. Add the class or section in this row and upload again.");
        for (UUID sectionId : sections) for (String subject : subjects) {
            List<UUID> offerings = jdbc.query("""
                    select co.course_offering_id from app.course_offering co
                    join app.subject s on s.tenant_id=co.tenant_id and s.subject_id=co.subject_id
                    join app.section sec on sec.tenant_id=co.tenant_id and sec.academic_session_id=co.academic_session_id
                      -- The offering must be for this section's own class (school) or semester (college), exactly as the
                      -- check step matches it; without this, a subject taught in two classes matched twice and was refused.
                      and ((sec.class_id is not null and co.class_id=sec.class_id)
                        or (sec.semester_id is not null and co.semester_id=sec.semester_id))
                    join app.academic_session ac on ac.tenant_id=sec.tenant_id and ac.academic_session_id=sec.academic_session_id
                    where co.tenant_id=? and co.institution_id=? and sec.section_id=?
                      and lower(s.subject_name)=lower(?) and s.status='ACTIVE'
                    """, (rs,n)->rs.getObject(1,UUID.class), actor.tenantId(), institutionId, sectionId, subject);
            if (offerings.size()!=1) throw new BusinessRuleViolationException("SUBJECT_NOT_FOUND",
                    "The subject '" + subject + "' was not found uniquely for the selected class or section. Add or correct it in Setup > Academic structure, then upload again.");
            // Same 3-teacher limit as the Subject teachers screen (SubjectAllocationService.MAX_TEACHERS_PER_SUBJECT).
            Integer teachersNow = jdbc.queryForObject("""
                    select count(*) from app.subject_allocation
                    where tenant_id=? and course_offering_id=? and section_id=? and status='ACTIVE'
                    """, Integer.class, actor.tenantId(), offerings.get(0), sectionId);
            if (teachersNow != null && teachersNow >= com.edu360.api.academic.SubjectAllocationService.MAX_TEACHERS_PER_SUBJECT)
                throw new BusinessRuleViolationException("SUBJECT_TEACHER_LIMIT",
                        "'" + subject + "' already has " + com.edu360.api.academic.SubjectAllocationService.MAX_TEACHERS_PER_SUBJECT
                        + " teachers in one of this row's sections, the most allowed. Remove this subject from the row, or remove a teacher first in Subject teachers.");
            jdbc.update("""
                    insert into app.subject_allocation
                    (tenant_id,subject_allocation_id,institution_id,course_offering_id,section_id,staff_assignment_id,status,created_by,updated_by)
                    values (?,?,?,?,?,?,'ACTIVE',?,?)
                    """, actor.tenantId(), UUID.randomUUID(), institutionId, offerings.get(0), sectionId,
                    staffAssignmentId, actor.userAccountId(), actor.userAccountId());
        }
        checklist.checklist(actor, institutionId, staffId);
        return new Created(staffId, row.fullName(), created.login().email(), row.roleCode(),
                created.login().temporaryPassword());
    }


    static AssignRoleRequest departmentHodAssignment(UUID institutionId, UUID departmentId) {
        return new AssignRoleRequest(null, "HEAD_OF_DEPARTMENT", ScopeType.DEPARTMENT,
                institutionId, departmentId, null, null);
    }

    private void assertActorMayAssign(RbacPrincipal actor, UUID institutionId, String targetRole) {
        StaffImportRoleHierarchy.Problem problem = StaffImportRoleHierarchy.assignProblem(
                jdbc, actor.tenantId(), actor.userAccountId(), institutionId, targetRole);
        if (problem != null) throw new BusinessRuleViolationException(problem.code(), problem.message());
    }


    private List<UUID> resolveSections(UUID tenantId, UUID institutionId, String classes, String academicYearText) {
        List<String> names = split(classes);
        if (names.isEmpty()) return List.of();
        boolean college=Boolean.TRUE.equals(jdbc.queryForObject(
                "select upper(institution_type)='COLLEGE' from app.institution where tenant_id=? and institution_id=?",
                Boolean.class,tenantId,institutionId));
        boolean explicitYear=academicYearText!=null && !academicYearText.isBlank();
        Integer academicYear;
        if (explicitYear) {
            academicYear=StaffCsvRowValidator.yearOf(academicYearText);
            if (academicYear==null) throw new BusinessRuleViolationException("INVALID_ACADEMIC_YEAR","Write the academic year like 2026 or 2026-27.");
            if (academicYear<2000 || academicYear>2200) throw new BusinessRuleViolationException("INVALID_ACADEMIC_YEAR","Enter an academic year between 2000 and 2200.");
            Integer exists=jdbc.queryForObject("select count(*) from app.academic_session where tenant_id=? and (institution_id=? or institution_id is null) and academic_year=?",
                    Integer.class,tenantId,institutionId,academicYear);
            if (exists==null || exists==0) throw new BusinessRuleViolationException("ACADEMIC_YEAR_NOT_FOUND","The academic year was not found for this institution. Add it in academic setup or leave the field blank to use the current active year.");
        } else {
            academicYear=jdbc.queryForObject("select max(academic_year) from app.academic_session where tenant_id=? and (institution_id=? or institution_id is null) and status='ACTIVE'",
                    Integer.class,tenantId,institutionId);
            if (academicYear==null) throw new BusinessRuleViolationException("ACTIVE_ACADEMIC_YEAR_MISSING","No active academic year is configured for this institution. Set one in academic setup before importing classes.");
        }
        List<UUID> resolved = new ArrayList<>();
        for (String name : names) {
            String[] pair = name.split("/", -1);
            List<UUID> ids;
            if (college && pair.length==3) {
                ids=jdbc.query("""
                        select sec.section_id from app.section sec
                        join app.academic_session ac on ac.tenant_id=sec.tenant_id and ac.academic_session_id=sec.academic_session_id
                        join app.semester sm on sm.tenant_id=sec.tenant_id and sm.semester_id=sec.semester_id
                        join app.program_year py on py.tenant_id=sm.tenant_id and py.program_year_id=sm.program_year_id
                        join app.program p on p.tenant_id=py.tenant_id and p.program_id=py.program_id
                        where sec.tenant_id=? and sec.institution_id=? and sec.status='ACTIVE'
                          and ac.academic_year=? and (?=true or ac.status='ACTIVE')
                          and lower(p.program_name)=lower(?) and lower(sm.label)=lower(?) and lower(sec.section_name)=lower(?)
                        """,(rs,n)->rs.getObject(1,UUID.class),tenantId,institutionId,academicYear,explicitYear,pair[0].trim(),pair[1].trim(),pair[2].trim());
            } else if (!college && pair.length==2) {
                ids=jdbc.query("""
                        select sec.section_id from app.section sec
                        join app.academic_session ac on ac.tenant_id=sec.tenant_id and ac.academic_session_id=sec.academic_session_id
                        join app.school_class sc on sc.tenant_id=sec.tenant_id and sc.class_id=sec.class_id
                        where sec.tenant_id=? and sec.institution_id=? and sec.status='ACTIVE'
                          and ac.academic_year=? and (?=true or ac.status='ACTIVE')
                          and lower(sc.class_name)=lower(?) and lower(sec.section_name)=lower(?)
                        """,(rs,n)->rs.getObject(1,UUID.class),tenantId,institutionId,academicYear,explicitYear,pair[0].trim(),pair[1].trim());
            } else {
                throw new BusinessRuleViolationException("CLASS_FORMAT_INVALID",college
                        ? "Enter each college class as Program/Semester/Section, separated by semicolons. Correct the row and upload again."
                        : "Enter each school class as Class/Section, separated by semicolons. Correct the row and upload again.");
            }
            if (ids.size()!=1) throw new BusinessRuleViolationException("CLASS_OR_SECTION_NOT_FOUND",
                    "The class, program or section '" + name + "' was not found uniquely. Add or correct it in Setup > Academic structure, then upload again.");
            resolved.add(ids.get(0));
        }
        return List.copyOf(resolved);
    }
    /** The same rule as the check step: "98765 43210" and "919876543210" both become +919876543210. */
    private static String normalizeMobile(String value) {
        String mobile = com.edu360.api.identity.PersonValues.mobile(value);
        if (mobile == null) throw new BusinessRuleViolationException("INVALID_MOBILE",
                "Mobile '" + (value == null ? "" : value.trim()) + "' is not a mobile number. " + com.edu360.api.identity.PersonValues.MOBILE_HELP);
        return mobile;
    }
    private static List<String> split(String value) {
        if (value == null || value.isBlank()) return List.of();
        return java.util.Arrays.stream(value.split(";")).map(String::trim).filter(s->!s.isBlank()).toList();
    }
}
