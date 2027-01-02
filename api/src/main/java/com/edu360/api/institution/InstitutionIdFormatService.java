package com.edu360.api.institution;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.identity.InstitutionCodeFormat;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

@Service
public class InstitutionIdFormatService {
    private final JdbcTemplate jdbc;
    private final InstitutionRepository institutions;
    private final PermissionEvaluatorService permissions;
    private final AuditLogService audit;
    private final StudentProfileRepository students;
    private final StaffProfileRepository staff;

    public InstitutionIdFormatService(JdbcTemplate jdbc, InstitutionRepository institutions,
            PermissionEvaluatorService permissions, AuditLogService audit,
            StudentProfileRepository students, StaffProfileRepository staff) {
        this.jdbc = jdbc;
        this.institutions = institutions;
        this.permissions = permissions;
        this.audit = audit;
        this.students = students;
        this.staff = staff;
    }

    @Transactional(readOnly = true)
    public InstitutionIdFormatsResponse get(RbacPrincipal actor, UUID institutionId) {
        permissions.authorize(actor, "INSTITUTION_CREATE_DRAFT", RbacScope.tenant(), RbacTarget.NONE);
        institutions.findByIdTenantIdAndIdInstitutionId(actor.tenantId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found."));
        String student = findPattern("app.student_code_sequence", actor.tenantId(), institutionId);
        String staffFormat = findPattern("app.staff_code_sequence", actor.tenantId(), institutionId);
        return new InstitutionIdFormatsResponse(student, staffFormat,
                isLocked(actor.tenantId(), institutionId, "STUDENT"),
                isLocked(actor.tenantId(), institutionId, "STAFF"));
    }

    @Transactional
    public InstitutionIdFormatsResponse set(RbacPrincipal actor, UUID institutionId,
            InstitutionIdFormatsRequest request) {
        permissions.authorize(actor, "INSTITUTION_CREATE_DRAFT", RbacScope.tenant(), RbacTarget.NONE);
        Institution institution = institutions.findByIdTenantIdAndIdInstitutionId(actor.tenantId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found."));
        InstitutionCodeFormat studentFormat = parse(request.studentIdFormat(), "studentIdFormat");
        InstitutionCodeFormat staffFormat = request.staffIdFormat() == null || request.staffIdFormat().isBlank()
                ? null : parse(request.staffIdFormat(), "staffIdFormat");

        validateDistinctive(studentFormat, "studentIdFormat");
        if (staffFormat != null) validateDistinctive(staffFormat, "staffIdFormat");

        String oldStudent = findPattern("app.student_code_sequence", actor.tenantId(), institutionId);
        String oldStaff = findPattern("app.staff_code_sequence", actor.tenantId(), institutionId);
        // "New IDs only": a style already in use may change, with a reason. Existing IDs are never rewritten.
        String studentReason = requireChangeReason(isLocked(actor.tenantId(), institutionId, "STUDENT"),
                oldStudent, studentFormat.value(), request.reason(), "The Student ID style");
        String staffReason = requireChangeReason(isLocked(actor.tenantId(), institutionId, "STAFF"),
                oldStaff, staffFormat == null ? null : staffFormat.value(), request.reason(), "The Staff ID style");
        String reason = studentReason != null ? studentReason : staffReason;

        validateNoClash(actor.tenantId(), institutionId, studentFormat, "STUDENT", "studentIdFormat");
        if (staffFormat != null) validateNoClash(actor.tenantId(), institutionId, staffFormat, "STAFF", "staffIdFormat");

        upsertStudentPattern(actor, institutionId, studentFormat.value());
        jdbc.query("SELECT app.ensure_institution_code_sequence(?,?,?)",
                rs -> null, actor.tenantId(), institutionId, "STUDENT");

        if (staffFormat == null) {
            jdbc.update("DELETE FROM app.staff_code_sequence WHERE tenant_id=? AND institution_id=?",
                    actor.tenantId(), institutionId);
        } else {
            upsertStaffPattern(actor, institutionId, staffFormat.value());
            jdbc.query("SELECT app.ensure_institution_code_sequence(?,?,?)",
                    rs -> null, actor.tenantId(), institutionId, "STAFF");
        }

        Map<String, Object> newValues = new LinkedHashMap<>();
        newValues.put("student_id_format", studentFormat.value());
        newValues.put("staff_id_format", staffFormat == null ? "" : staffFormat.value());
        addChangeReason(newValues, reason);
        audit.record(new AuditEntry(AuditEventType.INSTITUTION_ID_FORMAT_UPDATED,
                "INSTITUTION_CREATE_DRAFT", "INSTITUTION", institutionId, institutionId,
                Map.of("student_id_format", oldStudent == null ? "" : oldStudent,
                        "staff_id_format", oldStaff == null ? "" : oldStaff),
                newValues, 1, "N", "SUCCESS"));

        return new InstitutionIdFormatsResponse(studentFormat.value(),
                staffFormat == null ? null : staffFormat.value(),
                isLocked(actor.tenantId(), institutionId, "STUDENT"),
                isLocked(actor.tenantId(), institutionId, "STAFF"));
    }

    /** Shortest and longest reason accepted when a style that is already in use changes. */
    static final int REASON_MIN = 5;
    static final int REASON_MAX = 500;

    /**
     * "New IDs only" (product decision, 2026-12-13): a Student or Staff ID style may change even after IDs
     * were made from it. Existing people keep their IDs - nothing here ever updates student_profile or
     * staff_profile - and only new people get the new style. Because the change is visible to everyone who
     * reads IDs, it needs a reason, which is kept in the audit log.
     *
     * Collisions: the number counter (the per-institution PostgreSQL sequence) is kept, not reset, so a new
     * style continues from the last number used. {@link #nextStudentCode} and {@link #resolveStaffCode}
     * still skip any code that already exists, and the tenant-wide unique indexes on student_code /
     * staff_code (migration 29) are the final guard, so a new style can never re-issue an existing ID.
     *
     * @return the trimmed reason when one was needed, otherwise null
     */
    static String requireChangeReason(boolean inUse, String oldPattern, String newPattern, String reason,
            String label) {
        if (!inUse || java.util.Objects.equals(oldPattern, newPattern)) return null;
        String trimmed = reason == null ? "" : reason.trim();
        if (trimmed.length() < REASON_MIN || trimmed.length() > REASON_MAX) {
            throw new BusinessRuleViolationException("ID_FORMAT_REASON_REQUIRED",
                    label + " is already in use. Write why you are changing it (" + REASON_MIN + " to "
                            + REASON_MAX + " characters). Existing IDs stay the same; only new people get the new style.",
                    "reason");
        }
        return trimmed;
    }

    private static void addChangeReason(Map<String, Object> newValues, String reason) {
        if (reason == null) return;
        newValues.put("reason", reason);
        newValues.put("applies_to", "NEW_IDS_ONLY");
    }

    private void authorizeStaffFormat(RbacPrincipal actor, UUID institutionId) {
        permissions.authorize(actor, "STAFF_RECORD_MANAGE",
                permissions.targetScope(actor, institutionId, null), RbacTarget.NONE);
    }

    /**
     * Student ID style for whoever edits this institution's student records (School Admin, College Admin,
     * Records Officer: ref.standard_role_action STUDENT_RECORD_EDIT, "Own institution") - the student
     * counterpart of STAFF_RECORD_MANAGE for the Staff ID style.
     */
    private void authorizeStudentFormat(RbacPrincipal actor, UUID institutionId) {
        permissions.authorize(actor, "STUDENT_RECORD_EDIT",
                permissions.targetScope(actor, institutionId, null), RbacTarget.NONE);
    }

    /** The Student ID style of one institution, for whoever manages its student records (for example the School Admin). */
    @Transactional(readOnly = true)
    public InstitutionIdFormatsResponse getStudentFormat(RbacPrincipal actor, UUID institutionId) {
        authorizeStudentFormat(actor, institutionId);
        institutions.findByIdTenantIdAndIdInstitutionId(actor.tenantId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found."));
        return new InstitutionIdFormatsResponse(
                findPattern("app.student_code_sequence", actor.tenantId(), institutionId),
                findPattern("app.staff_code_sequence", actor.tenantId(), institutionId),
                isLocked(actor.tenantId(), institutionId, "STUDENT"),
                isLocked(actor.tenantId(), institutionId, "STAFF"));
    }

    /**
     * Sets only the Student ID style. Same rules as {@link #set}: required, distinctive, no clash with
     * another institution, and a reason when the style is already in use (new IDs only).
     */
    @Transactional
    public InstitutionIdFormatsResponse setStudentFormat(RbacPrincipal actor, UUID institutionId,
            String studentIdFormat, String reason) {
        authorizeStudentFormat(actor, institutionId);
        institutions.findByIdTenantIdAndIdInstitutionId(actor.tenantId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found."));
        if (studentIdFormat == null || studentIdFormat.isBlank()) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED",
                    "Enter a Student ID style. New students need one to get an ID.", "studentIdFormat");
        }
        InstitutionCodeFormat studentFormat = parse(studentIdFormat, "studentIdFormat");
        validateDistinctive(studentFormat, "studentIdFormat");
        String oldStudent = findPattern("app.student_code_sequence", actor.tenantId(), institutionId);
        String changeReason = requireChangeReason(isLocked(actor.tenantId(), institutionId, "STUDENT"),
                oldStudent, studentFormat.value(), reason, "The Student ID style");
        validateNoClash(actor.tenantId(), institutionId, studentFormat, "STUDENT", "studentIdFormat");
        upsertStudentPattern(actor, institutionId, studentFormat.value());
        jdbc.query("SELECT app.ensure_institution_code_sequence(?,?,?)",
                rs -> null, actor.tenantId(), institutionId, "STUDENT");
        Map<String, Object> newValues = new LinkedHashMap<>();
        newValues.put("student_id_format", studentFormat.value());
        addChangeReason(newValues, changeReason);
        audit.record(new AuditEntry(AuditEventType.INSTITUTION_ID_FORMAT_UPDATED,
                "STUDENT_RECORD_EDIT", "INSTITUTION", institutionId, institutionId,
                Map.of("student_id_format", oldStudent == null ? "" : oldStudent),
                newValues, 1, "N", "SUCCESS"));
        return getStudentFormat(actor, institutionId);
    }

    /** The Staff ID style of one institution, for whoever manages its staff records (for example the School Admin). */
    @Transactional(readOnly = true)
    public InstitutionIdFormatsResponse getStaffFormat(RbacPrincipal actor, UUID institutionId) {
        authorizeStaffFormat(actor, institutionId);
        institutions.findByIdTenantIdAndIdInstitutionId(actor.tenantId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found."));
        return new InstitutionIdFormatsResponse(
                findPattern("app.student_code_sequence", actor.tenantId(), institutionId),
                findPattern("app.staff_code_sequence", actor.tenantId(), institutionId),
                isLocked(actor.tenantId(), institutionId, "STUDENT"),
                isLocked(actor.tenantId(), institutionId, "STAFF"));
    }

    /**
     * Sets only the Staff ID style. Student ID style stays with the people who create institutions.
     * Same rules as {@link #set}: the style must be distinctive, must not clash with another institution,
     * and needs a reason when staff IDs have already been made from it (new IDs only; existing IDs stay).
     * Clearing an in-use style also needs a reason: new staff then get the default style.
     */
    @Transactional
    public InstitutionIdFormatsResponse setStaffFormat(RbacPrincipal actor, UUID institutionId, String staffIdFormat,
            String reason) {
        authorizeStaffFormat(actor, institutionId);
        institutions.findByIdTenantIdAndIdInstitutionId(actor.tenantId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found."));
        InstitutionCodeFormat staffFormat = staffIdFormat == null || staffIdFormat.isBlank()
                ? null : parse(staffIdFormat, "staffIdFormat");
        if (staffFormat != null) validateDistinctive(staffFormat, "staffIdFormat");
        String oldStaff = findPattern("app.staff_code_sequence", actor.tenantId(), institutionId);
        String changeReason = requireChangeReason(isLocked(actor.tenantId(), institutionId, "STAFF"),
                oldStaff, staffFormat == null ? null : staffFormat.value(), reason, "The Staff ID style");
        if (staffFormat == null) {
            jdbc.update("DELETE FROM app.staff_code_sequence WHERE tenant_id=? AND institution_id=?",
                    actor.tenantId(), institutionId);
        } else {
            validateNoClash(actor.tenantId(), institutionId, staffFormat, "STAFF", "staffIdFormat");
            upsertStaffPattern(actor, institutionId, staffFormat.value());
            jdbc.query("SELECT app.ensure_institution_code_sequence(?,?,?)",
                    rs -> null, actor.tenantId(), institutionId, "STAFF");
        }
        Map<String, Object> newValues = new LinkedHashMap<>();
        newValues.put("staff_id_format", staffFormat == null ? "" : staffFormat.value());
        addChangeReason(newValues, changeReason);
        audit.record(new AuditEntry(AuditEventType.INSTITUTION_ID_FORMAT_UPDATED,
                "STAFF_RECORD_MANAGE", "INSTITUTION", institutionId, institutionId,
                Map.of("staff_id_format", oldStaff == null ? "" : oldStaff),
                newValues, 1, "N", "SUCCESS"));
        return getStaffFormat(actor, institutionId);
    }

    /**
     * System bootstrap only (TenantManagementService, standalone-tenant auto-provisioning): sets
     * the student ID format for a brand-new institution that has no other institution in the
     * tenant to clash with and no student yet to lock the format against, so the checks {@link
     * #set} runs (authorization, clash, lock) do not apply and must not be run with an actor who
     * does not hold INSTITUTION_CREATE_DRAFT (true of SCHOOL_ADMIN/COLLEGE_ADMIN, see that
     * action's own javadoc) - this is why it exists as a separate method rather than a parameter
     * on {@link #set}.
     */
    @Transactional
    public void setSystemDefault(RbacPrincipal actor, UUID institutionId, String studentIdFormat) {
        InstitutionCodeFormat format = parse(studentIdFormat, "studentIdFormat");
        upsertStudentPattern(actor, institutionId, format.value());
        jdbc.query("SELECT app.ensure_institution_code_sequence(?,?,?)",
                rs -> null, actor.tenantId(), institutionId, "STUDENT");
    }

    /** Codes may have been typed by hand ahead of the counter, so skip past a long run of used numbers before giving up. */
    private static final int MAX_CODE_ATTEMPTS = 2000;

    /** True when this institution has a Student ID format, so a code can be generated for new students. */
    @Transactional(readOnly = true)
    public boolean hasStudentFormat(UUID tenantId, UUID institutionId) {
        return findPattern("app.student_code_sequence", tenantId, institutionId) != null;
    }

    /** Allocate a never-reused student code. Call within the transaction that inserts the profile. */
    @Transactional
    public String nextStudentCode(UUID tenantId, UUID institutionId, int academicSessionStartYear) {
        Institution institution = institutions.findByIdTenantIdAndIdInstitutionId(tenantId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found."));
        String pattern = findPattern("app.student_code_sequence", tenantId, institutionId);
        if (pattern == null) {
            throw new BusinessRuleViolationException("STUDENT_ID_FORMAT_NOT_SET",
                    "Set the Student ID format in Institution settings before creating students.");
        }
        InstitutionCodeFormat format = InstitutionCodeFormat.parse(pattern);
        for (int attempt = 0; attempt < MAX_CODE_ATTEMPTS; attempt++) {
            Long sequence = jdbc.queryForObject(
                    "SELECT app.next_institution_code_value(?,?,?)",
                    Long.class, tenantId, institutionId, "STUDENT");
            String code = format.render(institution.getInstitutionCode(), academicSessionStartYear, sequence);
            if (!students.existsByTenantIdAndStudentCode(tenantId, code)) return code;
            // A collision consumes this value; the next attempt advances the PostgreSQL sequence.
        }
        throw new DuplicateResourceException("The next student ID is already in use. Open Institution settings and raise the starting number of the Student ID format, then try again.");
    }

    /** HR-supplied codes win; otherwise use the optional institution staff format or fail closed. */
    @Transactional
    public String resolveStaffCode(UUID tenantId, UUID institutionId, String suppliedCode, int joiningYear) {
        if (suppliedCode != null && !suppliedCode.isBlank()) {
            String code = suppliedCode.trim().toUpperCase(java.util.Locale.ROOT);
            // QA S4d (2026-12-13): a typed ID is letters, digits and - / _ only, up to 30 characters.
            if (code.length() > 30 || !code.matches("[A-Z0-9][A-Z0-9/_-]*")) {
                throw new BusinessRuleViolationException("VALIDATION_FAILED",
                        "Use letters, digits and - / _ only, up to 30 characters. Or leave it empty to have one made for you.",
                        "staffCode");
            }
            if (staff.existsByIdTenantIdAndStaffCode(tenantId, code)) {
                throw new DuplicateResourceException("This staff ID is already used. Enter another, or leave it empty to have one made for you.", "staffCode");
            }
            return code;
        }
        String pattern = findPattern("app.staff_code_sequence", tenantId, institutionId);
        if (pattern == null) {
            // Staff ID is optional: with no format set, start the default one so the code is made for them.
            pattern = createDefaultStaffPattern(tenantId, institutionId);
        }
        Institution institution = institutions.findByIdTenantIdAndIdInstitutionId(tenantId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("Institution not found."));
        InstitutionCodeFormat format = InstitutionCodeFormat.parse(pattern);
        for (int attempt = 0; attempt < MAX_CODE_ATTEMPTS; attempt++) {
            Long sequence = jdbc.queryForObject("SELECT app.next_institution_code_value(?,?,?)",
                    Long.class, tenantId, institutionId, "STAFF");
            String code;
            try {
                code = format.renderWithin(institution.getInstitutionCode(), joiningYear, sequence, MAX_STAFF_CODE_LENGTH);
            } catch (IllegalArgumentException tooLong) {
                throw new BusinessRuleViolationException("STAFF_ID_FORMAT_TOO_LONG",
                        "The Staff ID style makes IDs longer than " + MAX_STAFF_CODE_LENGTH
                                + " characters. Choose a shorter Staff ID style on the Staff page, then try again.");
            }
            if (!staff.existsByIdTenantIdAndStaffCode(tenantId, code)) return code;
        }
        throw new DuplicateResourceException("The next staff ID is already in use. Enter a staff ID by hand, or raise the starting number of the Staff ID format in Institution settings, then try again.");
    }

    /** Same limit as ck_staff_profile_staff_code. */
    static final int MAX_STAFF_CODE_LENGTH = 30;

    /** The Staff ID style used when an institution has not chosen one, for example ABC-ST-26-0001. */
    static final String DEFAULT_STAFF_ID_FORMAT = "{INST}-ST-{YY}-{SEQ:4}";

    private String createDefaultStaffPattern(UUID tenantId, UUID institutionId) {
        int created = jdbc.update("""
                INSERT INTO app.staff_code_sequence
                    (tenant_id,staff_code_sequence_id,institution_id,pattern,last_value,created_by,updated_by)
                SELECT i.tenant_id, ?, i.institution_id, ?, 0, i.created_by, i.created_by
                  FROM app.institution i
                 WHERE i.tenant_id=? AND i.institution_id=?
                """, UUID.randomUUID(), DEFAULT_STAFF_ID_FORMAT, tenantId, institutionId);
        if (created == 0) throw new ResourceNotFoundException("Institution not found.");
        jdbc.query("SELECT app.ensure_institution_code_sequence(?,?,?)",
                rs -> null, tenantId, institutionId, "STAFF");
        return DEFAULT_STAFF_ID_FORMAT;
    }

    private InstitutionCodeFormat parse(String value, String field) {
        try { return InstitutionCodeFormat.parse(value); }
        catch (IllegalArgumentException ex) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", field + ": " + ex.getMessage());
        }
    }

    private void validateDistinctive(InstitutionCodeFormat format, String field) {
        if (!format.includesInstitutionToken() && format.fixedText().isBlank()) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED",
                    field + " must contain {INST} or distinguishing literal text.");
        }
    }

    private void validateNoClash(UUID tenantId, UUID institutionId, InstitutionCodeFormat candidate,
            String kind, String field) {
        String table = "STUDENT".equals(kind) ? "app.student_code_sequence" : "app.staff_code_sequence";
        List<PatternRow> rows = jdbc.query("""
                SELECT s.pattern, i.institution_name
                  FROM %s s
                  JOIN app.institution i
                    ON i.tenant_id=s.tenant_id AND i.institution_id=s.institution_id
                 WHERE s.tenant_id=? AND s.institution_id<>?
                """.formatted(table),
                (rs, row) -> new PatternRow(rs.getString(1), rs.getString(2)), tenantId, institutionId);
        for (PatternRow row : rows) {
            InstitutionCodeFormat existing = InstitutionCodeFormat.parse(row.pattern());
            if (candidate.clashesWith(existing)) {
                throw new BusinessRuleViolationException("ID_FORMAT_CLASH",
                        field + " clashes with institution '" + row.institutionName() + "'.");
            }
        }
    }

    private String findPattern(String table, UUID tenantId, UUID institutionId) {
        if ("app.student_code_sequence".equals(table)) {
            return jdbc.query("SELECT pattern FROM app.student_code_sequence WHERE tenant_id=? AND institution_id=?",
                    rs -> rs.next() ? rs.getString(1) : null, tenantId, institutionId);
        }
        return jdbc.query("SELECT pattern FROM app.staff_code_sequence WHERE tenant_id=? AND institution_id=?",
                rs -> rs.next() ? rs.getString(1) : null, tenantId, institutionId);
    }

    private boolean isLocked(UUID tenantId, UUID institutionId, String kind) {
        Boolean locked = jdbc.queryForObject("SELECT app.institution_code_format_locked(?,?,?)",
                Boolean.class, tenantId, institutionId, kind);
        return Boolean.TRUE.equals(locked);
    }

    private void upsertStudentPattern(RbacPrincipal actor, UUID institutionId, String pattern) {
        List<UUID> ids = jdbc.query("SELECT student_code_sequence_id FROM app.student_code_sequence WHERE tenant_id=? AND institution_id=? FOR UPDATE",
                (rs, row) -> rs.getObject(1, UUID.class), actor.tenantId(), institutionId);
        if (ids.isEmpty()) {
            jdbc.update("""
                    INSERT INTO app.student_code_sequence
                    (tenant_id,student_code_sequence_id,institution_id,pattern,last_value,created_by,updated_by)
                    VALUES (?,?,?,?,0,?,?)
                    """, actor.tenantId(), UUID.randomUUID(), institutionId, pattern,
                    actor.userAccountId(), actor.userAccountId());
        } else {
            jdbc.update("UPDATE app.student_code_sequence SET pattern=?,updated_by=? WHERE tenant_id=? AND institution_id=?",
                    pattern, actor.userAccountId(), actor.tenantId(), institutionId);
        }
    }

    private void upsertStaffPattern(RbacPrincipal actor, UUID institutionId, String pattern) {
        List<UUID> ids = jdbc.query("SELECT staff_code_sequence_id FROM app.staff_code_sequence WHERE tenant_id=? AND institution_id=? FOR UPDATE",
                (rs, row) -> rs.getObject(1, UUID.class), actor.tenantId(), institutionId);
        if (ids.isEmpty()) {
            jdbc.update("""
                    INSERT INTO app.staff_code_sequence
                    (tenant_id,staff_code_sequence_id,institution_id,pattern,last_value,created_by,updated_by)
                    VALUES (?,?,?,?,0,?,?)
                    """, actor.tenantId(), UUID.randomUUID(), institutionId, pattern,
                    actor.userAccountId(), actor.userAccountId());
        } else {
            jdbc.update("UPDATE app.staff_code_sequence SET pattern=?,updated_by=? WHERE tenant_id=? AND institution_id=?",
                    pattern, actor.userAccountId(), actor.tenantId(), institutionId);
        }
    }

    private record PatternRow(String pattern, String institutionName) {}
}
