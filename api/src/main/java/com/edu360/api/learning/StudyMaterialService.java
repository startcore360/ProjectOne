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
 * Study material (D1 8.7, D5 uploadStudyMaterial / listStudyMaterials): a teacher shares a file with one section or
 * one subject group. A teacher role uploads only for what it teaches. Nothing here needs an approval.
 */
@Service
public class StudyMaterialService {
    static final String SELECT = """
            SELECT m.study_material_id AS "id", m.institution_id AS "institutionId", m.course_offering_id AS "courseOfferingId",
                   m.section_id AS "sectionId", m.subject_group_id AS "subjectGroupId", m.title AS "title",
                   m.description AS "description", m.file_id AS "fileId", m.uploaded_by AS "uploadedBy", m.status AS "status",
                   m.created_at AS "createdAt", m.row_version AS "version", sub.subject_name AS "subjectName",
                   COALESCE(g.group_name, concat_ws(' - ', COALESCE(sc.class_name, sem.label), sec.section_name)) AS "audience",
                   ua.display_name AS "uploadedByName", f.original_filename AS "fileName", f.size_bytes AS "fileSize",
                   (f.scan_status = 'CLEAN' AND f.status = 'ACTIVE') AS "fileReady",
                   (f.scan_status NOT IN ('CLEAN','PENDING') OR f.status <> 'ACTIVE') AS "fileRefused"
              FROM app.study_material m
              JOIN app.course_offering co ON co.tenant_id=m.tenant_id AND co.course_offering_id=m.course_offering_id
              JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
              JOIN app.file_object f ON f.tenant_id=m.tenant_id AND f.file_id=m.file_id
              LEFT JOIN app.section sec ON sec.tenant_id=m.tenant_id AND sec.section_id=m.section_id
              LEFT JOIN app.subject_group g ON g.tenant_id=m.tenant_id AND g.subject_group_id=m.subject_group_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=co.tenant_id AND sc.class_id=co.class_id
              LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.semester_id=co.semester_id
              LEFT JOIN app.user_account ua ON ua.tenant_id=m.tenant_id AND ua.user_account_id=m.uploaded_by
            """;
    /** The caller teaches this subject to this section or group today. One parameter: the user. */
    static final String TAUGHT = """
            EXISTS (SELECT 1 FROM app.subject_allocation al
                      JOIN app.staff_assignment sa ON sa.tenant_id=al.tenant_id AND sa.staff_assignment_id=al.staff_assignment_id
                      JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                     WHERE al.tenant_id=m.tenant_id AND al.course_offering_id=m.course_offering_id AND al.status='ACTIVE' AND sa.status='ACTIVE'
                       AND sp.user_account_id=? AND (al.section_id=m.section_id OR al.subject_group_id=m.subject_group_id))
            """;

    private final JdbcTemplate jdbc;
    private final LearningAccess access;
    private final TeacherSectionAccess teachers;
    private final AuditLogService audit;

    public StudyMaterialService(JdbcTemplate jdbc, LearningAccess access, TeacherSectionAccess teachers, AuditLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.teachers = teachers;
        this.audit = audit;
    }

    public record CreateRequest(UUID institutionId, UUID courseOfferingId, UUID sectionId, UUID subjectGroupId,
                                String title, String description, UUID fileId) {}

    /**
     * Staff list. A teacher role sees its own uploads, what it teaches, and (class teacher) its own section. A
     * department role sees its department and its own uploads. Leadership sees the institution.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> list(UUID tenant, TenantPrincipal actor, UUID institution) {
        UUID department = access.authorizeList(tenant, actor, institution, "STUDY_MATERIAL_VIEW", "STUDY_MATERIAL_UPLOAD", "TENANT_OVERSIGHT_VIEW");
        StringBuilder sql = new StringBuilder(SELECT).append(" WHERE m.tenant_id=? AND m.institution_id=? AND m.status='ACTIVE'");
        List<Object> args = new ArrayList<>(List.of(tenant, institution));
        if (teachers.isRestricted()) {
            UUID[] own = "CLASS_TEACHER".equals(com.edu360.api.tenant.TenantContext.currentActiveRoleCode())
                    ? teachers.classTeacherSections(tenant, actor.userAccountId()).toArray(new UUID[0]) : new UUID[0];
            sql.append(" AND (m.uploaded_by=? OR m.section_id = ANY (?) OR ").append(TAUGHT).append(")");
            args.add(actor.userAccountId());
            args.add(own);
            args.add(actor.userAccountId());
        } else if (department != null) {
            sql.append("""
                     AND (m.uploaded_by=? OR EXISTS (SELECT 1 FROM app.program_year py
                          JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
                         WHERE py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id AND pr.department_id=?))
                    """);
            args.add(actor.userAccountId());
            args.add(department);
        }
        sql.append(" ORDER BY m.created_at DESC LIMIT 500");
        return Map.of("items", jdbc.queryForList(sql.toString(), args.toArray()),
                "canUpload", access.holds(tenant, actor, "STUDY_MATERIAL_UPLOAD", institution),
                "canOpen", access.holds(tenant, actor, "STUDY_MATERIAL_VIEW", institution));
    }

    /** Sections and groups the caller may share a file with: only what they teach (D2 "Assigned subjects"). */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> choices(UUID tenant, TenantPrincipal actor, UUID institution) {
        access.authorizeList(tenant, actor, institution, "STUDY_MATERIAL_UPLOAD");
        return jdbc.queryForList("""
                SELECT DISTINCT al.course_offering_id AS "courseOfferingId", al.section_id AS "sectionId",
                       al.subject_group_id AS "subjectGroupId", sub.subject_name AS "subjectName",
                       COALESCE(g.group_name, concat_ws(' - ', COALESCE(sc.class_name, sem.label), sec.section_name)) AS "audience"
                  FROM app.subject_allocation al
                  JOIN app.staff_assignment sa ON sa.tenant_id=al.tenant_id AND sa.staff_assignment_id=al.staff_assignment_id
                  JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                  JOIN app.course_offering co ON co.tenant_id=al.tenant_id AND co.course_offering_id=al.course_offering_id
                  JOIN app.academic_session ses ON ses.tenant_id=co.tenant_id AND ses.academic_session_id=co.academic_session_id
                  JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
                  LEFT JOIN app.section sec ON sec.tenant_id=al.tenant_id AND sec.section_id=al.section_id
                  LEFT JOIN app.subject_group g ON g.tenant_id=al.tenant_id AND g.subject_group_id=al.subject_group_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=co.tenant_id AND sc.class_id=co.class_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.semester_id=co.semester_id
                 WHERE al.tenant_id=? AND al.institution_id=? AND sp.user_account_id=? AND al.status='ACTIVE' AND sa.status='ACTIVE'
                   AND ses.status<>'CLOSED' AND COALESCE(sec.status, g.status)='ACTIVE'
                 ORDER BY "audience", "subjectName"
                """, tenant, institution, actor.userAccountId());
    }

    @Transactional
    public Map<String, Object> create(UUID tenant, TenantPrincipal actor, CreateRequest request) {
        access.requireStaff(actor);
        if (request.institutionId() == null || request.courseOfferingId() == null || request.fileId() == null) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose a class, a subject and a file.");
        }
        if ((request.sectionId() == null) == (request.subjectGroupId() == null)) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose one section or one subject group.", "sectionId");
        }
        String title = LearningAccess.clean(request.title());
        String description = LearningAccess.clean(request.description());
        if (title == null || title.length() > 200) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Enter a title of 1 to 200 characters.", "title");
        }
        if (description != null && description.length() > 2000) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "The description can have at most 2000 characters.", "description");
        }
        LearningAccess.Offering offering = access.offering(tenant, request.institutionId(), request.courseOfferingId());
        // "Assigned subjects": permission at the caller's own scope, then the teaching check. An HOD may teach outside the department.
        access.authorizeList(tenant, actor, request.institutionId(), "STUDY_MATERIAL_UPLOAD");
        if ("CLOSED".equals(offering.sessionStatus())) {
            throw new BusinessRuleViolationException("ACADEMIC_YEAR_CLOSED", "This academic year is closed. Material can be added only to an open year.");
        }
        boolean teaches = choices(tenant, actor, request.institutionId()).stream().anyMatch(row ->
                request.courseOfferingId().equals(row.get("courseOfferingId"))
                        && java.util.Objects.equals(request.sectionId(), row.get("sectionId"))
                        && java.util.Objects.equals(request.subjectGroupId(), row.get("subjectGroupId")));
        if (!teaches) {
            throw new BusinessRuleViolationException("SUBJECT_NOT_TAUGHT",
                    "You can share material only for a subject you teach in this class. Ask your Admin to give you this subject.", "courseOfferingId");
        }
        access.requireOwnUpload(tenant, actor, request.institutionId(), request.fileId(), "STUDY_MATERIAL");
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.study_material (tenant_id, study_material_id, institution_id, course_offering_id, section_id,
                    subject_group_id, title, description, file_id, uploaded_by, created_by, updated_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
                """, tenant, id, request.institutionId(), request.courseOfferingId(), request.sectionId(), request.subjectGroupId(),
                title, description, request.fileId(), actor.userAccountId(), actor.userAccountId(), actor.userAccountId());
        audit.record(new AuditEntry(AuditEventType.CREATE, "STUDY_MATERIAL_UPLOAD", "STUDY_MATERIAL", id, request.institutionId(),
                null, Map.of("courseOfferingId", request.courseOfferingId(), "fileId", request.fileId()), 1, "N", "SUCCESS"));
        return one(tenant, id);
    }

    /** Takes a material out of use. Only the person who uploaded it; the record and file are kept. */
    @Transactional
    public Map<String, Object> archive(UUID tenant, TenantPrincipal actor, UUID id, String ifMatch) {
        access.requireStaff(actor);
        Map<String, Object> row = one(tenant, id);
        UUID institution = (UUID) row.get("institutionId");
        access.authorizeList(tenant, actor, institution, "STUDY_MATERIAL_UPLOAD");
        if (!actor.userAccountId().equals(row.get("uploadedBy"))) {
            throw new BusinessRuleViolationException("STUDY_MATERIAL_OWNER_REQUIRED", "Only the teacher who uploaded this material can remove it.");
        }
        if ("ARCHIVED".equals(row.get("status"))) return row;
        if (jdbc.update("UPDATE app.study_material SET status='ARCHIVED', updated_by=? WHERE tenant_id=? AND study_material_id=? AND row_version=?",
                actor.userAccountId(), tenant, id, LearningAccess.requireVersion(ifMatch)) == 0) throw LearningAccess.versionConflict();
        audit.record(new AuditEntry(AuditEventType.EDIT, "STUDY_MATERIAL_UPLOAD", "STUDY_MATERIAL", id, institution,
                Map.of("status", "ACTIVE"), Map.of("status", "ARCHIVED"), 1, "N", "SUCCESS"));
        return one(tenant, id);
    }

    /** What one student (or their parent) sees: active material of their current section and subject groups. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> forStudent(UUID tenant, UUID institution, UUID student) {
        return jdbc.queryForList(SELECT + """
                 WHERE m.tenant_id=? AND m.institution_id=? AND m.status='ACTIVE'
                   AND EXISTS (SELECT 1 FROM app.student_enrollment e
                                WHERE e.tenant_id=m.tenant_id AND e.institution_id=m.institution_id AND e.student_profile_id=?
                                  AND e.academic_session_id=co.academic_session_id AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                                  AND (e.section_id=m.section_id OR (g.status='ACTIVE' AND EXISTS (SELECT 1 FROM app.subject_group_member gm
                                       WHERE gm.tenant_id=e.tenant_id AND gm.enrollment_id=e.enrollment_id AND gm.subject_group_id=m.subject_group_id))))
                 ORDER BY m.created_at DESC LIMIT 500
                """, tenant, institution, student);
    }

    private Map<String, Object> one(UUID tenant, UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList(SELECT + " WHERE m.tenant_id=? AND m.study_material_id=?", tenant, id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Study material not found.");
        return rows.get(0);
    }
}
