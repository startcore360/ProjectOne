package com.edu360.api.imports;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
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
            String department, String joiningDate, String employmentType, String qualification, String experienceYears) {}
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
        if (institutionId == null) add(issues, "institutionId", "REQUIRED_FIELD", "Choose an institution before importing staff.");
        return new Result(roleCode, joined, List.copyOf(issues));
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
