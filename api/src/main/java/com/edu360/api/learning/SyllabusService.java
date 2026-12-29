package com.edu360.api.learning;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.student.TeacherSectionAccess;

/**
 * Syllabus of a subject (D1 A42, D4 app.syllabus): DRAFT, then PUBLISHED, then SUPERSEDED by the next version. College:
 * HOD and Department Coordinator for their department. School: School Admin and Vice-Principal. Fields beyond text and
 * file are the open decision OD-131. No approval step.
 */
@Service
public class SyllabusService {
    private static final String SELECT = """
            SELECT s.syllabus_id AS "id", s.institution_id AS "institutionId", s.subject_id AS "subjectId",
                   s.academic_session_id AS "academicSessionId", s.version_no AS "versionNo", s.content_text AS "contentText",
                   s.file_id AS "fileId", s.status AS "status", s.updated_at AS "updatedAt", s.row_version AS "version",
                   sub.subject_name AS "subjectName", sub.subject_code AS "subjectCode", ses.session_label AS "academicSessionName",
                   f.original_filename AS "fileName", (f.scan_status='CLEAN' AND f.status='ACTIVE') AS "fileReady",
                   (f.scan_status NOT IN ('CLEAN','PENDING') OR f.status<>'ACTIVE') AS "fileRefused"
              FROM app.syllabus s
              JOIN app.subject sub ON sub.tenant_id=s.tenant_id AND sub.subject_id=s.subject_id
              LEFT JOIN app.academic_session ses ON ses.tenant_id=s.tenant_id AND ses.academic_session_id=s.academic_session_id
              LEFT JOIN app.file_object f ON f.tenant_id=s.tenant_id AND f.file_id=s.file_id
            """;
    /** Subjects taught in a department's programs. One parameter: the department. The outer query must name the subject "sub". */
    private static final String IN_DEPARTMENT = """
            EXISTS (SELECT 1 FROM app.course_offering dco
                      JOIN app.semester dsem ON dsem.tenant_id=dco.tenant_id AND dsem.semester_id=dco.semester_id
                      JOIN app.program_year dpy ON dpy.tenant_id=dsem.tenant_id AND dpy.program_year_id=dsem.program_year_id
                      JOIN app.program dpr ON dpr.tenant_id=dpy.tenant_id AND dpr.program_id=dpy.program_id
                     WHERE dco.tenant_id=sub.tenant_id AND dco.subject_id=sub.subject_id AND dpr.department_id=?)
            """;
    private static final int MAX_TEXT = 50_000;

    private final JdbcTemplate jdbc;
    private final LearningAccess access;
    private final TeacherSectionAccess teachers;
    private final AuditLogService audit;

    public SyllabusService(JdbcTemplate jdbc, LearningAccess access, TeacherSectionAccess teachers, AuditLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.teachers = teachers;
        this.audit = audit;
    }

    public record CreateRequest(UUID institutionId, UUID subjectId, UUID academicSessionId, String contentText, UUID fileId) {}
    public record UpdateRequest(String contentText, UUID fileId) {}

    /** Every version for a person who maintains it; otherwise only what is published, limited to a teacher's subjects (class teacher: also the own class). */
    @Transactional(readOnly = true)
    public Map<String, Object> list(UUID tenant, TenantPrincipal actor, UUID institution) {
        UUID department = access.authorizeList(tenant, actor, institution, "SYLLABUS_VIEW", "SYLLABUS_MANAGE", "TENANT_OVERSIGHT_VIEW");
        boolean manages = access.holds(tenant, actor, "SYLLABUS_MANAGE", institution);
        StringBuilder where = new StringBuilder(" WHERE s.tenant_id=? AND s.institution_id=?");
        List<Object> args = new ArrayList<>(List.of(tenant, institution));
        if (!manages) where.append(" AND s.status='PUBLISHED'");
        if (department != null) {
            where.append(" AND ").append(IN_DEPARTMENT);
            args.add(department);
        }
        if (teachers.isRestricted()) {
            where.append("""
                     AND (EXISTS (SELECT 1 FROM app.subject_allocation al
                          JOIN app.course_offering co ON co.tenant_id=al.tenant_id AND co.course_offering_id=al.course_offering_id
                          JOIN app.staff_assignment sa ON sa.tenant_id=al.tenant_id AND sa.staff_assignment_id=al.staff_assignment_id
                          JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                         WHERE al.tenant_id=s.tenant_id AND co.subject_id=s.subject_id AND al.status='ACTIVE' AND sa.status='ACTIVE' AND sp.user_account_id=?)
                      OR EXISTS (SELECT 1 FROM app.section sec
                          JOIN app.course_offering co ON co.tenant_id=sec.tenant_id AND co.academic_session_id=sec.academic_session_id
                               AND (co.class_id=sec.class_id OR co.semester_id=sec.semester_id)
                         WHERE sec.tenant_id=s.tenant_id AND co.subject_id=s.subject_id AND sec.section_id = ANY (?)))
                    """);
            args.add(actor.userAccountId());
            // D3 "Own classes": a class teacher also reads every subject of the own class.
            args.add("CLASS_TEACHER".equals(com.edu360.api.tenant.TenantContext.currentActiveRoleCode())
                    ? teachers.classTeacherSections(tenant, actor.userAccountId()).toArray(new UUID[0]) : new UUID[0]);
        }
        where.append(" ORDER BY sub.subject_name, s.version_no DESC");
        List<Map<String, Object>> subjects = List.of();
        if (manages) {
            List<Object> subjectArgs = new ArrayList<>(List.of(tenant, institution));
            String limit = "";
            if (department != null) {
                limit = " AND " + IN_DEPARTMENT;
                subjectArgs.add(department);
            }
            subjects = jdbc.queryForList("SELECT sub.subject_id AS \"subjectId\", sub.subject_name AS \"subjectName\", sub.subject_code AS \"subjectCode\""
                    + " FROM app.subject sub WHERE sub.tenant_id=? AND sub.institution_id=? AND sub.status='ACTIVE'" + limit
                    + " ORDER BY sub.subject_name", subjectArgs.toArray());
        }
        // The years come with the list, because an HOD may not read the academic sessions of the setup pages.
        List<Map<String, Object>> years = manages ? jdbc.queryForList("""
                SELECT DISTINCT ses.academic_session_id AS "academicSessionId", ses.session_label AS "sessionLabel", ses.start_date AS "startDate"
                  FROM app.course_offering co JOIN app.academic_session ses ON ses.tenant_id=co.tenant_id AND ses.academic_session_id=co.academic_session_id
                 WHERE co.tenant_id=? AND co.institution_id=? AND ses.status<>'CLOSED' ORDER BY ses.start_date DESC
                """, tenant, institution) : List.of();
        return Map.of("items", jdbc.queryForList(SELECT + where, args.toArray()), "canManage", manages, "subjects", subjects, "years", years,
                "canOpen", access.holds(tenant, actor, "SYLLABUS_VIEW", institution) || manages);
    }

    @Transactional
    public Map<String, Object> create(UUID tenant, TenantPrincipal actor, CreateRequest request) {
        access.requireStaff(actor);
        if (request.institutionId() == null || request.subjectId() == null) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose a subject.", "subjectId");
        }
        lockSubject(tenant, request.institutionId(), request.subjectId());
        authorizeManage(tenant, actor, request.institutionId(), request.subjectId());
        if (request.academicSessionId() != null && !Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app.course_offering WHERE tenant_id=? AND institution_id=? AND subject_id=? AND academic_session_id=?)
                """, Boolean.class, tenant, request.institutionId(), request.subjectId(), request.academicSessionId()))) {
            throw new BusinessRuleViolationException("REFERENCE_NOT_FOUND", "This subject is not taught in the chosen academic year.", "academicSessionId");
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app.syllabus WHERE tenant_id=? AND subject_id=? AND academic_session_id IS NOT DISTINCT FROM ?::uuid AND status='DRAFT')
                """, Boolean.class, tenant, request.subjectId(), request.academicSessionId()))) {
            throw new BusinessRuleViolationException("SYLLABUS_DRAFT_EXISTS", "This subject already has a draft. Edit or publish that draft first.");
        }
        String text = text(request.contentText(), request.fileId());
        if (request.fileId() != null) access.requireOwnUpload(tenant, actor, request.institutionId(), request.fileId(), "SYLLABUS");
        Integer version = jdbc.queryForObject("""
                SELECT COALESCE(max(version_no),0)+1 FROM app.syllabus WHERE tenant_id=? AND subject_id=? AND academic_session_id IS NOT DISTINCT FROM ?::uuid
                """, Integer.class, tenant, request.subjectId(), request.academicSessionId());
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.syllabus (tenant_id, syllabus_id, institution_id, subject_id, academic_session_id, version_no,
                    content_text, file_id, status, created_by, updated_by) VALUES (?,?,?,?,?,?,?,?,'DRAFT',?,?)
                """, tenant, id, request.institutionId(), request.subjectId(), request.academicSessionId(), version, text,
                request.fileId(), actor.userAccountId(), actor.userAccountId());
        audit.record(new AuditEntry(AuditEventType.CREATE, "SYLLABUS_MANAGE", "SYLLABUS", id, request.institutionId(), null,
                Map.of("subjectId", request.subjectId(), "versionNo", version, "status", "DRAFT"), 1, "N", "SUCCESS"));
        return one(tenant, id);
    }

    @Transactional
    public Map<String, Object> update(UUID tenant, TenantPrincipal actor, UUID id, UpdateRequest request, String ifMatch) {
        Map<String, Object> row = managed(tenant, actor, id);
        if (!"DRAFT".equals(row.get("status"))) {
            throw new BusinessRuleViolationException("INVALID_STATUS_CHANGE", "A published syllabus cannot be changed. Start a new version.");
        }
        String text = text(request.contentText(), request.fileId());
        UUID institution = (UUID) row.get("institutionId");
        if (request.fileId() != null && !request.fileId().equals(row.get("fileId"))) {
            access.requireOwnUpload(tenant, actor, institution, request.fileId(), "SYLLABUS");
        }
        if (jdbc.update("""
                UPDATE app.syllabus SET content_text=?, file_id=?, updated_by=? WHERE tenant_id=? AND syllabus_id=? AND row_version=? AND status='DRAFT'
                """, text, request.fileId(), actor.userAccountId(), tenant, id, LearningAccess.requireVersion(ifMatch)) == 0) throw LearningAccess.versionConflict();
        audit.record(new AuditEntry(AuditEventType.EDIT, "SYLLABUS_MANAGE", "SYLLABUS", id, institution, null,
                Map.of("hasText", text != null, "hasFile", request.fileId() != null), 1, "N", "SUCCESS"));
        return one(tenant, id);
    }

    /** Publishes a draft. The version that was published before becomes SUPERSEDED and is kept. */
    @Transactional
    public Map<String, Object> publish(UUID tenant, TenantPrincipal actor, UUID id, String ifMatch) {
        Map<String, Object> row = managed(tenant, actor, id);
        UUID institution = (UUID) row.get("institutionId");
        lockSubject(tenant, institution, (UUID) row.get("subjectId"));
        if (!"DRAFT".equals(row.get("status"))) throw new BusinessRuleViolationException("INVALID_STATUS_CHANGE", "Only a draft can be published.");
        if (row.get("fileId") != null && !Boolean.TRUE.equals(row.get("fileReady"))) {
            throw new BusinessRuleViolationException("FILE_NOT_AVAILABLE", "The file is still waiting for the security check. Try again in a few minutes.");
        }
        jdbc.update("""
                UPDATE app.syllabus SET status='SUPERSEDED', updated_by=? WHERE tenant_id=? AND subject_id=?
                   AND academic_session_id IS NOT DISTINCT FROM ?::uuid AND status='PUBLISHED'
                """, actor.userAccountId(), tenant, row.get("subjectId"), row.get("academicSessionId"));
        if (jdbc.update("UPDATE app.syllabus SET status='PUBLISHED', updated_by=? WHERE tenant_id=? AND syllabus_id=? AND row_version=? AND status='DRAFT'",
                actor.userAccountId(), tenant, id, LearningAccess.requireVersion(ifMatch)) == 0) throw LearningAccess.versionConflict();
        audit.record(new AuditEntry(AuditEventType.EDIT, "SYLLABUS_MANAGE", "SYLLABUS", id, institution,
                Map.of("status", "DRAFT"), Map.of("status", "PUBLISHED"), 1, "N", "SUCCESS"));
        return one(tenant, id);
    }

    /** Published syllabus of the subjects of one student's current class or semester. A version for this year wins over a general one. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> forStudent(UUID tenant, UUID institution, UUID student) {
        return jdbc.queryForList(SELECT + """
                 WHERE s.tenant_id=? AND s.institution_id=? AND s.status='PUBLISHED'
                   AND EXISTS (SELECT 1 FROM app.student_enrollment e
                         JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.section_id=e.section_id
                         JOIN app.course_offering co ON co.tenant_id=e.tenant_id AND co.academic_session_id=e.academic_session_id
                              AND (co.class_id=sec.class_id OR co.semester_id=sec.semester_id)
                        WHERE e.tenant_id=s.tenant_id AND e.institution_id=s.institution_id AND e.student_profile_id=?
                          AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL AND co.subject_id=s.subject_id
                          AND (s.academic_session_id=e.academic_session_id OR (s.academic_session_id IS NULL AND NOT EXISTS (
                               SELECT 1 FROM app.syllabus y WHERE y.tenant_id=s.tenant_id AND y.subject_id=s.subject_id
                                  AND y.academic_session_id=e.academic_session_id AND y.status='PUBLISHED'))))
                 ORDER BY sub.subject_name
                """, tenant, institution, student);
    }

    private void authorizeManage(UUID tenant, TenantPrincipal actor, UUID institution, UUID subject) {
        access.authorizeAnyDepartment(tenant, actor, "SYLLABUS_MANAGE", institution, access.departmentsOfSubject(tenant, institution, subject));
    }

    private Map<String, Object> managed(UUID tenant, TenantPrincipal actor, UUID id) {
        access.requireStaff(actor);
        Map<String, Object> row = one(tenant, id);
        authorizeManage(tenant, actor, (UUID) row.get("institutionId"), (UUID) row.get("subjectId"));
        return row;
    }

    /** One writer per subject at a time, so version numbers and the single published version stay correct. */
    private void lockSubject(UUID tenant, UUID institution, UUID subject) {
        if (jdbc.queryForList("SELECT subject_id FROM app.subject WHERE tenant_id=? AND institution_id=? AND subject_id=? FOR UPDATE",
                tenant, institution, subject).isEmpty()) throw new ResourceNotFoundException("Subject not found in this institution.");
    }

    private static String text(String value, UUID fileId) {
        String text = LearningAccess.clean(value);
        if (text == null && fileId == null) throw new BusinessRuleViolationException("VALIDATION_FAILED", "Write the syllabus or attach a file.", "contentText");
        if (text != null && text.length() > MAX_TEXT) throw new BusinessRuleViolationException("VALIDATION_FAILED", "The syllabus can have at most 50000 characters.", "contentText");
        return text;
    }

    private Map<String, Object> one(UUID tenant, UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList(SELECT + " WHERE s.tenant_id=? AND s.syllabus_id=?", tenant, id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Syllabus not found.");
        return rows.get(0);
    }
}
