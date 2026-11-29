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
    private static final Pattern MOBILE = Pattern.compile("^\\+?[1-9][0-9]{7,14}$");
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
    public record Result(String roleCode, LocalDate joinedOn, List<Issue> issues) {
        public boolean valid() { return issues.isEmpty(); }
    }

    public Result validate(Row row, java.util.UUID tenantId, java.util.UUID institutionId,
            Set<String> seenEmails, boolean college) {
        List<Issue> issues = new ArrayList<>();
        if (blank(row.fullName())) add(issues, "fullName", "REQUIRED_FIELD", "Enter the staff member's full name.");
        if (blank(row.email())) add(issues, "email", "REQUIRED_FIELD", "Enter an email address for sign-in.");
        else {
            String email = row.email().trim().toLowerCase(Locale.ROOT);
            if (!EMAIL.matcher(email).matches()) add(issues, "email", "INVALID_EMAIL", "Enter a valid email address, such as name@example.com.");
            else if (!seenEmails.add(email) || jdbc.queryForObject(
                    "select exists(select 1 from app.user_account where tenant_id=? and lower(email)=?)",
                    Boolean.class, tenantId, email)) add(issues, "email", "DUPLICATE_EMAIL", "This email is repeated in the file or already belongs to an account in this tenant. Use a different email address.");
        }
        if (blank(row.mobile())) add(issues, "mobile", "REQUIRED_FIELD", "Enter a mobile number.");
        else if (!MOBILE.matcher(row.mobile().trim().replaceAll("[\\s()-]", "")).matches())
            add(issues, "mobile", "INVALID_MOBILE", "Enter a mobile number with 8 to 15 digits and an optional leading +.");
        String roleCode = mapRole(row.role(), college, issues);
        LocalDate joined = null;
        if (blank(row.joiningDate())) add(issues, "joiningDate", "REQUIRED_FIELD", "Enter the joining date in YYYY-MM-DD format.");
        else try { joined = LocalDate.parse(row.joiningDate().trim()); }
        catch (DateTimeParseException ex) { add(issues, "joiningDate", "INVALID_DATE", "Enter the joining date in YYYY-MM-DD format."); }
        if (blank(row.employmentType())) add(issues, "employmentType", "REQUIRED_FIELD", "Choose PERMANENT, CONTRACT, PART_TIME or VISITING.");
        else if (!EMPLOYMENT_TYPES.contains(row.employmentType().trim().toUpperCase(Locale.ROOT)))
            add(issues, "employmentType", "INVALID_EMPLOYMENT_TYPE", "Employment type must be PERMANENT, CONTRACT, PART_TIME or VISITING.");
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
        else validateAcademicNames(row,tenantId,institutionId,college,issues);
        return new Result(roleCode, joined, List.copyOf(issues));
    }


    private void validateAcademicNames(Row row, java.util.UUID tenantId, java.util.UUID institutionId,
            boolean college, List<Issue> issues) {
        boolean explicitYear=!blank(row.academicYear());
        Integer academicYear;
        if (!explicitYear && split(row.classes()).isEmpty() && split(row.subjects()).isEmpty()) {
            academicYear=null;
        } else if (explicitYear) {
            try { academicYear=Integer.valueOf(row.academicYear().trim()); }
            catch (NumberFormatException ex) {
                add(issues,"academicYear","INVALID_ACADEMIC_YEAR","Enter academic year as a four-digit year, for example 2026.");
                return;
            }
            if (academicYear<2000 || academicYear>2200) {
                add(issues,"academicYear","INVALID_ACADEMIC_YEAR","Enter an academic year between 2000 and 2200.");
                return;
            }
            Integer exists=jdbc.queryForObject("select count(*) from app.academic_session where tenant_id=? and (institution_id=? or institution_id is null) and academic_year=?",
                    Integer.class,tenantId,institutionId,academicYear);
            if (exists==null || exists==0) {
                add(issues,"academicYear","ACADEMIC_YEAR_NOT_FOUND","The academic year was not found for this institution. Add it in academic setup or leave the field blank to use the current active year.");
                return;
            }
        } else {
            academicYear=jdbc.queryForObject("select max(academic_year) from app.academic_session where tenant_id=? and (institution_id=? or institution_id is null) and status='ACTIVE'",
                    Integer.class,tenantId,institutionId);
            if (academicYear==null) {
                add(issues,"academicYear","ACTIVE_ACADEMIC_YEAR_MISSING","No active academic year is configured for this institution. Set one in academic setup before importing classes.");
                return;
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
                    "The class, program or section '"+token+"' was not found uniquely. Add or correct it in Setup > Academic structure, then upload again.");
            else sections.add(token);
        }
        List<String> subjects=split(row.subjects());
        if(!subjects.isEmpty()&&sections.isEmpty()) add(issues,"subjects","SUBJECT_CLASS_REQUIRED",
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
    }
    private static List<String> split(String value) {
        if(blank(value)) return List.of();
        return java.util.Arrays.stream(value.split(";")).map(String::trim).filter(s->!s.isBlank()).toList();
    }

    private String mapRole(String raw, boolean college, List<Issue> issues) {
        if (blank(raw)) { add(issues, "role", "REQUIRED_FIELD", "Choose a role: Teacher, Class Teacher, Accountant, Librarian, Office Staff, Principal or HOD."); return null; }
        String label = raw.trim().toUpperCase(Locale.ROOT);
        if (OWNER_POSTS.contains(label)) { add(issues, "role", "OWNER_POST_NOT_ALLOWED", "Owner and institution-admin posts cannot be created by staff import. Contact your institution owner."); return null; }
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
}
