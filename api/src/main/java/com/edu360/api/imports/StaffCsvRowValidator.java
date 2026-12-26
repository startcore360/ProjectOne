package com.edu360.api.imports;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Validation and Admin-facing role-name mapping for STAFF CSV rows. */
@Component
public class StaffCsvRowValidator {
    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Set<String> EMPLOYMENT_TYPES = Set.of("PERMANENT", "CONTRACT", "PART_TIME", "VISITING");
    private static final Set<String> OWNER_POSTS = Set.of("SCHOOL ADMIN", "COLLEGE ADMIN", "UNIVERSITY ADMIN", "MANAGEMENT");

    private final JdbcTemplate jdbc;
    public StaffCsvRowValidator(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record Row(String fullName, String email, String mobile, String role, String subjects, String classes,
            String department, String joiningDate, String employmentType, String qualification, String experienceYears,
            String academicYear) {
        public Row(String fullName, String email, String mobile, String role, String subjects, String classes,
                String department, String joiningDate, String employmentType, String qualification, String experienceYears) {
            this(fullName,email,mobile,role,subjects,classes,department,joiningDate,employmentType,qualification,experienceYears,null);
        }
    }
    public record Issue(String field, String code, String message) {}

    /**
     * What one staff file has already used, so a later row that clashes with an earlier one is caught in the check
     * (a second Principal, a second class teacher for a section, a fourth teacher for a subject). Only rows with no
     * problems reserve anything, because only they will be imported. The actor is used for the role-rank rule.
     */
    public static final class FileState {
        final Set<String> seenEmails;
        final java.util.UUID actorUserAccountId;
        int rowNumber;
        Integer principalRow;
        final java.util.Map<java.util.UUID, Integer> classTeacherRows = new java.util.HashMap<>();
        final java.util.Map<String, Integer> subjectTeachers = new java.util.HashMap<>();

        public FileState(Set<String> seenEmails, java.util.UUID actorUserAccountId) {
            this.seenEmails = seenEmails;
            this.actorUserAccountId = actorUserAccountId;
        }

        /** The row (as numbered in the file) that the next validate call is about. */
        public FileState row(int rowNumber) {
            this.rowNumber = rowNumber;
            return this;
        }
    }

    private static final int MAX_TEACHERS = com.edu360.api.academic.SubjectAllocationService.MAX_TEACHERS_PER_SUBJECT;
    private static final Set<String> PRINCIPALS = Set.of("SCHOOL_PRINCIPAL", "PRINCIPAL_COLLEGE");
    public record Result(String roleCode, LocalDate joinedOn, List<Issue> issues) {
        public boolean valid() { return issues.isEmpty(); }
    }

    public Result validate(Row row, java.util.UUID tenantId, java.util.UUID institutionId,
            Set<String> seenEmails, boolean college) {
        return validate(row, tenantId, institutionId, new FileState(seenEmails, null), college);
    }

    public Result validate(Row row, java.util.UUID tenantId, java.util.UUID institutionId,
            FileState file, boolean college) {
        Set<String> seenEmails = file.seenEmails;
        List<Issue> issues = new ArrayList<>();
        List<Runnable> reserve = new ArrayList<>();
        if (blank(row.fullName())) add(issues, "fullName", "REQUIRED_FIELD", "Enter the staff member's full name.");
        else if (row.fullName().trim().length() > 150)
            add(issues, "fullName", "INVALID_FIELD_LENGTH", "The name is too long: use at most 150 characters.");
        if (blank(row.email())) add(issues, "email", "REQUIRED_FIELD", "Enter an email address for sign-in.");
        else {
            String email = row.email().trim().toLowerCase(Locale.ROOT);
            if (!EMAIL.matcher(email).matches() || email.length() > 254) add(issues, "email", "INVALID_EMAIL", "Email '" + row.email().trim() + "' is not a valid email address. Write it like name@example.com.");
            else if (!seenEmails.add(email) || jdbc.queryForObject(
                    "select exists(select 1 from app.user_account where tenant_id=? and lower(email)=?)",
                    Boolean.class, tenantId, email)) add(issues, "email", "DUPLICATE_EMAIL", "This email is repeated in the file or already belongs to an account in this tenant. Use a different email address.");
        }
        if (blank(row.mobile())) add(issues, "mobile", "REQUIRED_FIELD", "Enter a mobile number.");
        else if (com.edu360.api.identity.PersonValues.mobile(row.mobile()) == null)
            add(issues, "mobile", "INVALID_MOBILE", "Mobile '" + row.mobile().trim() + "' is not a mobile number. " + com.edu360.api.identity.PersonValues.MOBILE_HELP);
        String roleCode = mapRole(row.role(), college, issues);
        LocalDate joined = null;
        if (blank(row.joiningDate())) add(issues, "joiningDate", "REQUIRED_FIELD", "Enter the joining date in YYYY-MM-DD format.");
        else try { joined = LocalDate.parse(row.joiningDate().trim()); }
        catch (DateTimeParseException ex) { add(issues, "joiningDate", "INVALID_DATE", "Joining date '" + row.joiningDate().trim()
                + "' is not in the right format. Write it as year-month-day, for example 2026-06-01. Excel often changes dates when you save a CSV: use the Excel template, or set the column to Text."); }
        // Same rule the add step applies (StaffDirectoryService.validateJoiningDate, existing staff), so "ready" means ready.
        if (joined != null && joined.isAfter(LocalDate.now()))
            add(issues, "joiningDate", "JOINING_DATE_IN_FUTURE", "The joining date cannot be in the future.");
        else if (joined != null && joined.getYear() < 1950)
            add(issues, "joiningDate", "JOINING_DATE_TOO_OLD", "Check the joining date: it is before 1950.");
        if (blank(row.employmentType())) add(issues, "employmentType", "REQUIRED_FIELD", "Choose PERMANENT, CONTRACT, PART_TIME or VISITING.");
        else if (!EMPLOYMENT_TYPES.contains(row.employmentType().trim().toUpperCase(Locale.ROOT)))
            add(issues, "employmentType", "INVALID_EMPLOYMENT_TYPE", "Employment type '" + row.employmentType().trim() + "' is not one we know. Use PERMANENT, CONTRACT, PART_TIME or VISITING.");
        if (!blank(row.experienceYears())) {
            try {
                BigDecimal years = new BigDecimal(row.experienceYears().trim());
                if (years.signum() < 0 || years.scale() > 1 || years.precision() > 4)
                    add(issues, "experienceYears", "INVALID_EXPERIENCE_YEARS", "Experience years must be between 0 and 999.9, with at most one decimal place.");
            } catch (NumberFormatException ex) {
                add(issues, "experienceYears", "INVALID_EXPERIENCE_YEARS", "Enter experience years as a number, for example 5 or 5.5.");
            }
        }
        if ("HEAD_OF_DEPARTMENT".equals(roleCode) && blank(row.department()))
            add(issues,"department","HOD_DEPARTMENT_REQUIRED","Choose the college department for this HOD in the CSV row.");
        if (institutionId == null) add(issues, "institutionId", "REQUIRED_FIELD", "Choose an institution before importing staff.");
        else {
            List<java.util.UUID> sectionIds = validateAcademicNames(row,tenantId,institutionId,college,issues);
            if (roleCode != null) {
                checkRoleRank(file, tenantId, institutionId, roleCode, issues);
                checkPrincipal(file, tenantId, institutionId, roleCode, issues, reserve);
                if ("CLASS_TEACHER".equals(roleCode)) checkClassTeacher(file, tenantId, sectionIds, issues, reserve);
            }
            checkSubjectTeachers(file, tenantId, institutionId, sectionIds, split(row.subjects()), issues, reserve);
        }
        if (issues.isEmpty()) reserve.forEach(Runnable::run);
        return new Result(roleCode, joined, List.copyOf(issues));
    }

    /** The same rank rule the save step applies (StaffImportRoleHierarchy.assignProblem). */
    private void checkRoleRank(FileState file, java.util.UUID tenantId, java.util.UUID institutionId, String roleCode,
            List<Issue> issues) {
        if (file.actorUserAccountId == null) return;
        StaffImportRoleHierarchy.Problem problem = StaffImportRoleHierarchy.assignProblem(
                jdbc, tenantId, file.actorUserAccountId, institutionId, roleCode);
        // "Could not verify your role" is about the person importing, not the row: the save step still refuses it.
        if (problem != null && "ROLE_ABOVE_ACTOR".equals(problem.code())) add(issues, "role", problem.code(), problem.message());
    }

    /** One Principal per institution: one already in post, or an earlier row of this file. */
    private void checkPrincipal(FileState file, java.util.UUID tenantId, java.util.UUID institutionId, String roleCode,
            List<Issue> issues, List<Runnable> reserve) {
        if (!PRINCIPALS.contains(roleCode)) return;
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from app.user_role_assignment ura
                join app.role_definition rd on rd.tenant_id=ura.tenant_id and rd.role_definition_id=ura.role_definition_id
                where ura.tenant_id=? and ura.institution_id=? and ura.status='ACTIVE'
                  and rd.role_code in ('SCHOOL_PRINCIPAL','PRINCIPAL_COLLEGE'))
                """, Boolean.class, tenantId, institutionId))) {
            add(issues, "role", "PRINCIPAL_ALREADY_ASSIGNED", "This institution already has a Principal, and there can be only one."
                    + " Choose another role, or end the current Principal's role first in Staff.");
        } else if (file.principalRow != null) {
            add(issues, "role", "PRINCIPAL_ALREADY_ASSIGNED", "Row " + file.principalRow + " of this file is already the Principal,"
                    + " and there can be only one. Choose another role for one of the two rows.");
        } else {
            int row = file.rowNumber;
            reserve.add(() -> file.principalRow = row);
        }
    }

    /** One class teacher per section: one already in post, or an earlier row of this file. */
    private void checkClassTeacher(FileState file, java.util.UUID tenantId, List<java.util.UUID> sectionIds,
            List<Issue> issues, List<Runnable> reserve) {
        for (java.util.UUID sectionId : sectionIds) {
            String section = sectionName(tenantId, sectionId);
            String current = jdbc.query("""
                    select sp.full_name from app.class_teacher_assignment cta
                    join app.staff_assignment sa on sa.tenant_id=cta.tenant_id and sa.staff_assignment_id=cta.staff_assignment_id
                    join app.staff_profile sp on sp.tenant_id=sa.tenant_id and sp.staff_profile_id=sa.staff_profile_id
                    where cta.tenant_id=? and cta.section_id=? and cta.effective_to is null limit 1
                    """, rs -> rs.next() ? rs.getString(1) : null, tenantId, sectionId);
            Integer earlier = file.classTeacherRows.get(sectionId);
            if (current != null) {
                add(issues, "classes", "CLASS_TEACHER_ALREADY_ASSIGNED", section + " already has a class teacher (" + current
                        + "). A section has one class teacher. Remove it from this row, or change the class teacher in Classes first.");
            } else if (earlier != null) {
                add(issues, "classes", "CLASS_TEACHER_ALREADY_ASSIGNED", "Row " + earlier + " of this file is already the class teacher of "
                        + section + ". A section has one class teacher: keep it on one row only.");
            } else {
                int row = file.rowNumber;
                reserve.add(() -> file.classTeacherRows.put(sectionId, row));
            }
        }
    }

    /** At most MAX_TEACHERS teachers per subject in a section, counting the teachers already in post and this file. */
    private void checkSubjectTeachers(FileState file, java.util.UUID tenantId, java.util.UUID institutionId,
            List<java.util.UUID> sectionIds, List<String> subjects, List<Issue> issues, List<Runnable> reserve) {
        for (java.util.UUID sectionId : sectionIds) for (String subject : subjects) {
            List<java.util.UUID> offerings = jdbc.queryForList("""
                    select co.course_offering_id from app.course_offering co
                    join app.subject s on s.tenant_id=co.tenant_id and s.subject_id=co.subject_id
                    join app.section sec on sec.tenant_id=co.tenant_id and sec.academic_session_id=co.academic_session_id
                      and ((sec.class_id is not null and co.class_id=sec.class_id)
                        or (sec.semester_id is not null and co.semester_id=sec.semester_id))
                    where co.tenant_id=? and co.institution_id=? and sec.section_id=?
                      and lower(s.subject_name)=lower(?) and s.status='ACTIVE'
                    """, java.util.UUID.class, tenantId, institutionId, sectionId, subject);
            if (offerings == null || offerings.size() != 1) continue;
            Integer now = jdbc.queryForObject("""
                    select count(*) from app.subject_allocation
                    where tenant_id=? and course_offering_id=? and section_id=? and status='ACTIVE'
                    """, Integer.class, tenantId, offerings.get(0), sectionId);
            String key = offerings.get(0) + "|" + sectionId;
            int inFile = file.subjectTeachers.getOrDefault(key, 0);
            if ((now == null ? 0 : now) + inFile >= MAX_TEACHERS) {
                add(issues, "subjects", "SUBJECT_TEACHER_LIMIT", "'" + subject + "' in " + sectionName(tenantId, sectionId)
                        + " already has " + MAX_TEACHERS + " teachers" + (inFile > 0 ? " (counting earlier rows of this file)" : "")
                        + ", the most allowed. Remove this subject from the row, or remove a teacher first in Subject teachers.");
            } else {
                reserve.add(() -> file.subjectTeachers.merge(key, 1, Integer::sum));
            }
        }
    }

    /** "LKG/A" (or the program/semester/section for a college) for messages; the id when it cannot be read. */
    private String sectionName(java.util.UUID tenantId, java.util.UUID sectionId) {
        List<String> names = jdbc.queryForList("""
                select coalesce(sc.class_name, sm.label, '') || '/' || sec.section_name from app.section sec
                left join app.school_class sc on sc.tenant_id=sec.tenant_id and sc.class_id=sec.class_id
                left join app.semester sm on sm.tenant_id=sec.tenant_id and sm.semester_id=sec.semester_id
                where sec.tenant_id=? and sec.section_id=?
                """, String.class, tenantId, sectionId);
        return names == null || names.isEmpty() ? "This section" : names.get(0);
    }


    private List<java.util.UUID> validateAcademicNames(Row row, java.util.UUID tenantId, java.util.UUID institutionId,
            boolean college, List<Issue> issues) {
        List<java.util.UUID> sectionIds = new ArrayList<>();
        boolean explicitYear=!blank(row.academicYear());
        Integer academicYear;
        if (!explicitYear && split(row.classes()).isEmpty() && split(row.subjects()).isEmpty()) {
            academicYear=null;
        } else if (explicitYear) {
            academicYear=yearOf(row.academicYear());
            if (academicYear==null) {
                add(issues,"academicYear","INVALID_ACADEMIC_YEAR","Write the academic year like 2026 or 2026-27."+yearsHint(tenantId,institutionId));
                return sectionIds;
            }
            if (academicYear<2000 || academicYear>2200) {
                add(issues,"academicYear","INVALID_ACADEMIC_YEAR","Enter an academic year between 2000 and 2200.");
                return sectionIds;
            }
            Integer exists=jdbc.queryForObject("select count(*) from app.academic_session where tenant_id=? and (institution_id=? or institution_id is null) and academic_year=?",
                    Integer.class,tenantId,institutionId,academicYear);
            if (exists==null || exists==0) {
                add(issues,"academicYear","ACADEMIC_YEAR_NOT_FOUND","Academic year "+academicYear+" is not set up in this school."+yearsHint(tenantId,institutionId)+" Or leave it empty to use the current year.");
                return sectionIds;
            }
        } else {
            academicYear=jdbc.queryForObject("select max(academic_year) from app.academic_session where tenant_id=? and (institution_id=? or institution_id is null) and status='ACTIVE'",
                    Integer.class,tenantId,institutionId);
            if (academicYear==null) {
                add(issues,"academicYear","ACTIVE_ACADEMIC_YEAR_MISSING","No active academic year is configured for this institution. Set one in academic setup before importing classes.");
                return sectionIds;
            }
        }
        List<String> sections=new ArrayList<>();
        for(String token:split(row.classes())) {
            String[] parts=token.split("/",-1);
            Integer count=0;
            if(college&&parts.length==3) {
                count=jdbc.queryForObject("""
                    select count(*) from app.section sec
                    join app.academic_session ac on ac.tenant_id=sec.tenant_id and ac.academic_session_id=sec.academic_session_id
                    join app.semester sm on sm.tenant_id=sec.tenant_id and sm.semester_id=sec.semester_id
                    join app.program_year py on py.tenant_id=sm.tenant_id and py.program_year_id=sm.program_year_id
                    join app.program p on p.tenant_id=py.tenant_id and p.program_id=py.program_id
                    where sec.tenant_id=? and sec.institution_id=? and sec.status='ACTIVE'
                      and ac.academic_year=? and (?=true or ac.status='ACTIVE')
                      and lower(p.program_name)=lower(?) and lower(sm.label)=lower(?) and lower(sec.section_name)=lower(?)
                    """,Integer.class,tenantId,institutionId,academicYear,explicitYear,parts[0].trim(),parts[1].trim(),parts[2].trim());
            } else if(!college&&parts.length==2) {
                count=jdbc.queryForObject("""
                    select count(*) from app.section sec join app.academic_session ac
                      on ac.tenant_id=sec.tenant_id and ac.academic_session_id=sec.academic_session_id
                    join app.school_class sc on sc.tenant_id=sec.tenant_id and sc.class_id=sec.class_id
                    where sec.tenant_id=? and sec.institution_id=? and sec.status='ACTIVE'
                      and ac.academic_year=? and (?=true or ac.status='ACTIVE')
                      and lower(sc.class_name)=lower(?) and lower(sec.section_name)=lower(?)
                    """,Integer.class,tenantId,institutionId,academicYear,explicitYear,parts[0].trim(),parts[1].trim());
            } else {
                add(issues,"classes","CLASS_FORMAT_INVALID",college
                        ? "Use Program/Semester/Section for each college class, separated by semicolons."
                        : "Use Class/Section for each school class, separated by semicolons.");
                continue;
            }
            if(count==null||count!=1) add(issues,"classes","CLASS_OR_SECTION_NOT_FOUND",
                    "'"+token.trim()+"' is not a class and section in this year."+(college?"":classesHint(tenantId,institutionId,academicYear,explicitYear))
                    +" Add it in Setup > Classes and sections, or correct the name.");
            else {
                sections.add(token);
                sectionIds.addAll(sectionIdsOf(tenantId,institutionId,college,parts,academicYear,explicitYear));
            }
        }
        List<String> subjects=split(row.subjects());
        if(!subjects.isEmpty()&&split(row.classes()).isEmpty()) add(issues,"subjects","SUBJECT_CLASS_REQUIRED",
                "Choose at least one class or section for the listed subjects.");
        for(String token:sections) for(String subject:subjects) {
            String[] parts=token.split("/",-1);
            Integer count=college?jdbc.queryForObject("""
                    select count(*) from app.course_offering co join app.subject s
                      on s.tenant_id=co.tenant_id and s.subject_id=co.subject_id
                    join app.section sec on sec.tenant_id=co.tenant_id and sec.academic_session_id=co.academic_session_id
                      and sec.semester_id=co.semester_id
                    join app.academic_session ac on ac.tenant_id=sec.tenant_id and ac.academic_session_id=sec.academic_session_id
                    join app.semester sm on sm.tenant_id=sec.tenant_id and sm.semester_id=sec.semester_id
                    join app.program_year py on py.tenant_id=sm.tenant_id and py.program_year_id=sm.program_year_id
                    join app.program p on p.tenant_id=py.tenant_id and p.program_id=py.program_id
                    where co.tenant_id=? and co.institution_id=? and ac.academic_year=? and (?=true or ac.status='ACTIVE')
                      and lower(p.program_name)=lower(?)
                      and lower(sm.label)=lower(?) and lower(sec.section_name)=lower(?)
                      and lower(s.subject_name)=lower(?) and s.status='ACTIVE'
                    """,Integer.class,tenantId,institutionId,academicYear,explicitYear,parts[0].trim(),parts[1].trim(),parts[2].trim(),subject)
                    :jdbc.queryForObject("""
                    select count(*) from app.course_offering co join app.subject s
                      on s.tenant_id=co.tenant_id and s.subject_id=co.subject_id
                    join app.section sec on sec.tenant_id=co.tenant_id and sec.academic_session_id=co.academic_session_id
                      and sec.class_id=co.class_id and sec.status='ACTIVE'
                    join app.academic_session ac on ac.tenant_id=sec.tenant_id and ac.academic_session_id=sec.academic_session_id
                    join app.school_class sc on sc.tenant_id=sec.tenant_id and sc.class_id=sec.class_id
                    where co.tenant_id=? and co.institution_id=? and ac.academic_year=? and (?=true or ac.status='ACTIVE')
                      and lower(sc.class_name)=lower(?)
                      and lower(sec.section_name)=lower(?) and lower(s.subject_name)=lower(?) and s.status='ACTIVE'
                    """,Integer.class,tenantId,institutionId,academicYear,explicitYear,parts[0].trim(),parts[1].trim(),subject);
            if(count==null||count!=1) add(issues,"subjects","SUBJECT_NOT_FOUND",
                    "The subject '"+subject+"' was not found for '"+token+"'. Add or correct it in Setup > Academic structure, then upload again.");
        }
        if(!blank(row.department())) {
            if(!college) add(issues,"department","DEPARTMENT_NOT_AVAILABLE","Departments are available only for colleges. Clear this field for a school.");
            else {
                Integer count=jdbc.queryForObject("select count(*) from app.department where tenant_id=? and institution_id=? and lower(department_name)=lower(?) and status='ACTIVE'",
                        Integer.class,tenantId,institutionId,row.department().trim());
                if(count==null||count!=1) add(issues,"department","DEPARTMENT_NOT_FOUND",
                        "The department was not found uniquely. Add or correct it in Setup > Academic structure, then upload again.");
            }
        }
        return sectionIds;
    }

    /** The id of the one section a name matched (same match as the count above); empty when it cannot be read. */
    private List<java.util.UUID> sectionIdsOf(java.util.UUID tenantId, java.util.UUID institutionId, boolean college,
            String[] parts, Integer academicYear, boolean explicitYear) {
        List<java.util.UUID> ids = college
                ? jdbc.queryForList("""
                    select sec.section_id from app.section sec
                    join app.academic_session ac on ac.tenant_id=sec.tenant_id and ac.academic_session_id=sec.academic_session_id
                    join app.semester sm on sm.tenant_id=sec.tenant_id and sm.semester_id=sec.semester_id
                    join app.program_year py on py.tenant_id=sm.tenant_id and py.program_year_id=sm.program_year_id
                    join app.program p on p.tenant_id=py.tenant_id and p.program_id=py.program_id
                    where sec.tenant_id=? and sec.institution_id=? and sec.status='ACTIVE'
                      and ac.academic_year=? and (?=true or ac.status='ACTIVE')
                      and lower(p.program_name)=lower(?) and lower(sm.label)=lower(?) and lower(sec.section_name)=lower(?)
                    """, java.util.UUID.class, tenantId, institutionId, academicYear, explicitYear, parts[0].trim(), parts[1].trim(), parts[2].trim())
                : jdbc.queryForList("""
                    select sec.section_id from app.section sec join app.academic_session ac
                      on ac.tenant_id=sec.tenant_id and ac.academic_session_id=sec.academic_session_id
                    join app.school_class sc on sc.tenant_id=sec.tenant_id and sc.class_id=sec.class_id
                    where sec.tenant_id=? and sec.institution_id=? and sec.status='ACTIVE'
                      and ac.academic_year=? and (?=true or ac.status='ACTIVE')
                      and lower(sc.class_name)=lower(?) and lower(sec.section_name)=lower(?)
                    """, java.util.UUID.class, tenantId, institutionId, academicYear, explicitYear, parts[0].trim(), parts[1].trim());
        return ids == null || ids.size() != 1 ? List.of() : ids;
    }
    private static List<String> split(String value) {
        if(blank(value)) return List.of();
        return java.util.Arrays.stream(value.split(";")).map(String::trim).filter(s->!s.isBlank()).toList();
    }

    private String mapRole(String raw, boolean college, List<Issue> issues) {
        if (blank(raw)) { add(issues, "role", "REQUIRED_FIELD", "Choose a role: Teacher, Class Teacher, Accountant, Librarian, Office Staff, Principal or HOD."); return null; }
        String label = raw.trim().toUpperCase(Locale.ROOT);
        if (OWNER_POSTS.contains(label)) { add(issues, "role", "OWNER_POST_NOT_ALLOWED", "'" + raw.trim() + "' cannot be added from a file, because it is a top post. Add this person one at a time in Users & roles > Create user, and remove this row."); return null; }
        return switch (label) {
            case "TEACHER" -> college ? "ASSISTANT_PROFESSOR" : "SUBJECT_TEACHER";
            case "CLASS TEACHER" -> college ? invalidHodRole(issues) : "CLASS_TEACHER";
            case "ACCOUNTANT" -> college ? "COLLEGE_ACCOUNTANT" : "SCHOOL_ACCOUNTANT";
            case "LIBRARIAN" -> college ? "LIBRARIAN" : "SCHOOL_LIBRARIAN";
            case "OFFICE STAFF" -> college ? "OFFICE_STAFF" : "SCHOOL_OFFICE_STAFF";
            case "PRINCIPAL" -> college ? "PRINCIPAL_COLLEGE" : "SCHOOL_PRINCIPAL";
            case "HOD" -> college ? "HEAD_OF_DEPARTMENT" : invalidHodRole(issues);
            default -> { add(issues, "role", "UNKNOWN_ROLE", "Choose one of the supported staff roles shown in the template."); yield null; }
        };
    }
    private String invalidHodRole(List<Issue> issues) {
        add(issues, "role", "ROLE_NOT_AVAILABLE", "This role is not available for this institution type. Choose a supported role.");
        return null;
    }
    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static void add(List<Issue> issues, String field, String code, String message) { issues.add(new Issue(field, code, message)); }

    /** "2026", "2026-27", "2026-2027" or "2026/27" all mean the year that starts in 2026. Anything else is null. */
    static Integer yearOf(String text) {
        if (text==null) return null;
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("^(\\d{4})(?:\\s*[-/–]\\s*(\\d{2}|\\d{4}))?$").matcher(text.trim());
        return m.matches()?Integer.valueOf(m.group(1)):null;
    }

    /** " Years you can use: 2027-28." or "" when none are set up. */
    private String yearsHint(java.util.UUID tenantId, java.util.UUID institutionId) {
        List<String> labels=jdbc.queryForList("""
                select coalesce(nullif(session_label,''),academic_year::text) from app.academic_session
                where tenant_id=? and (institution_id=? or institution_id is null) order by academic_year""",
                String.class,tenantId,institutionId);
        return labels.isEmpty()?"":" Years you can use: "+String.join(", ",labels)+".";
    }

    /** " Classes in this year: LKG (A, B), UKG (A)." — at most 12 classes, or "" when there are none. */
    private String classesHint(java.util.UUID tenantId, java.util.UUID institutionId, Integer academicYear, boolean explicitYear) {
        List<String> classes=jdbc.queryForList("""
                select sc.class_name||' ('||string_agg(sec.section_name,', ' order by sec.section_name)||')'
                from app.section sec
                join app.academic_session ac on ac.tenant_id=sec.tenant_id and ac.academic_session_id=sec.academic_session_id
                join app.school_class sc on sc.tenant_id=sec.tenant_id and sc.class_id=sec.class_id
                where sec.tenant_id=? and sec.institution_id=? and sec.status='ACTIVE'
                  and ac.academic_year=? and (?=true or ac.status='ACTIVE')
                group by sc.class_name, sc.display_order order by sc.display_order, sc.class_name limit 12""",
                String.class,tenantId,institutionId,academicYear,explicitYear);
        return classes.isEmpty()?" No classes are set up for this year yet."
                :" Classes in this year: "+String.join(", ",classes)+". Write one as Class/Section, for example "
                 +classes.get(0).replaceAll(" \\((\\S+?)[,)].*$","/$1")+".";
    }
}
