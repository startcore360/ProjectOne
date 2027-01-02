package com.edu360.api.learning;

import java.util.ArrayList;
import java.util.LinkedHashSet;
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
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.exception.ResourceNotFoundException;

/**
 * Subject groups (HI-05): students of several sections who take one subject together. Structure changes never rewrite
 * history (PQ-10, PQ-12): a group is archived, never deleted, and a student with attendance in the group stays in it.
 */
@Service
public class SubjectGroupService {
    private static final String SELECT = """
            SELECT g.subject_group_id AS "id", g.institution_id AS "institutionId", g.course_offering_id AS "courseOfferingId",
                   g.group_name AS "groupName", g.status AS "status", g.row_version AS "version", sub.subject_name AS "subjectName",
                   COALESCE(sc.class_name, concat_ws(' - ', pr.program_name, sem.label)) AS "className", ses.session_label AS "academicSessionName",
                   (SELECT count(*) FROM app.subject_group_member gm WHERE gm.tenant_id=g.tenant_id AND gm.subject_group_id=g.subject_group_id) AS "memberCount",
                   (SELECT string_agg(sp.full_name, ', ' ORDER BY sp.full_name) FROM app.subject_allocation al
                      JOIN app.staff_assignment sa ON sa.tenant_id=al.tenant_id AND sa.staff_assignment_id=al.staff_assignment_id
                      JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                     WHERE al.tenant_id=g.tenant_id AND al.subject_group_id=g.subject_group_id AND al.status='ACTIVE') AS "teachers"
              FROM app.subject_group g
              JOIN app.course_offering co ON co.tenant_id=g.tenant_id AND co.course_offering_id=g.course_offering_id
              JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
              JOIN app.academic_session ses ON ses.tenant_id=co.tenant_id AND ses.academic_session_id=co.academic_session_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=co.tenant_id AND sc.class_id=co.class_id
              LEFT JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.semester_id=co.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
            """;
    /** Current students of the class or semester the group's subject is taught to. */
    private static final String ELIGIBLE = """
              FROM app.subject_group g
              JOIN app.course_offering co ON co.tenant_id=g.tenant_id AND co.course_offering_id=g.course_offering_id
              JOIN app.section sec ON sec.tenant_id=co.tenant_id AND sec.institution_id=co.institution_id AND sec.academic_session_id=co.academic_session_id
                   AND (sec.class_id=co.class_id OR sec.semester_id=co.semester_id)
              JOIN app.student_enrollment e ON e.tenant_id=sec.tenant_id AND e.section_id=sec.section_id AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
              JOIN app.student_profile st ON st.tenant_id=e.tenant_id AND st.student_profile_id=e.student_profile_id AND st.status='ACTIVE'
             WHERE g.tenant_id=? AND g.subject_group_id=?
            """;

    private final JdbcTemplate jdbc;
    private final LearningAccess access;
    private final AuditLogService audit;

    public SubjectGroupService(JdbcTemplate jdbc, LearningAccess access, AuditLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.audit = audit;
    }

    public record CreateRequest(UUID institutionId, UUID courseOfferingId, String groupName) {}
    public record UpdateRequest(String groupName, String status) {}
    public record MembersRequest(List<UUID> enrollmentIds) {}

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(UUID tenant, TenantPrincipal actor, UUID institution) {
        UUID department = access.authorizeList(tenant, actor, institution, "STRUCTURE_MANAGE", "TIMETABLE_BUILD", "SUBJECT_ALLOCATE", "TENANT_OVERSIGHT_VIEW");
        List<Object> args = new ArrayList<>(List.of(tenant, institution));
        String limit = "";
        if (department != null) {
            limit = " AND pr.department_id=?";
            args.add(department);
        }
        return jdbc.queryForList(SELECT + " WHERE g.tenant_id=? AND g.institution_id=?" + limit
                + " ORDER BY g.status, ses.session_label DESC, sub.subject_name, g.group_name", args.toArray());
    }

    @Transactional
    public Map<String, Object> create(UUID tenant, TenantPrincipal actor, CreateRequest request) {
        access.requireStaff(actor);
        if (request.institutionId() == null || request.courseOfferingId() == null) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose a subject.", "courseOfferingId");
        }
        LearningAccess.Offering offering = access.offering(tenant, request.institutionId(), request.courseOfferingId());
        access.authorize(tenant, actor, "STRUCTURE_MANAGE", request.institutionId(), offering.departmentId());
        if ("CLOSED".equals(offering.sessionStatus())) {
            throw new BusinessRuleViolationException("ACADEMIC_YEAR_CLOSED", "This academic year is closed. Create the group in an open year.");
        }
        String name = name(request.groupName());
        requireFreeName(tenant, request.courseOfferingId(), name, null);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.subject_group (tenant_id, subject_group_id, institution_id, course_offering_id, group_name, created_by, updated_by)
                VALUES (?,?,?,?,?,?,?)
                """, tenant, id, request.institutionId(), request.courseOfferingId(), name, actor.userAccountId(), actor.userAccountId());
        audit.record(new AuditEntry(AuditEventType.CREATE, "STRUCTURE_MANAGE", "SUBJECT_GROUP", id, request.institutionId(), null,
                Map.of("courseOfferingId", request.courseOfferingId(), "status", "ACTIVE"), 1, "N", "SUCCESS"));
        return one(tenant, id);
    }

    @Transactional
    public Map<String, Object> update(UUID tenant, TenantPrincipal actor, UUID id, UpdateRequest request, String ifMatch) {
        Map<String, Object> row = managed(tenant, actor, id);
        String name = request.groupName() == null ? String.valueOf(row.get("groupName")) : name(request.groupName());
        String status = request.status() == null ? String.valueOf(row.get("status")) : request.status();
        if (!List.of("ACTIVE", "ARCHIVED").contains(status)) throw new BusinessRuleViolationException("VALIDATION_FAILED", "The status must be active or archived.", "status");
        requireFreeName(tenant, (UUID) row.get("courseOfferingId"), name, id);
        if ("ARCHIVED".equals(status) && "ACTIVE".equals(row.get("status")) && Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app.timetable_slot WHERE tenant_id=? AND subject_group_id=? AND status='PUBLISHED'
                                  AND COALESCE(valid_to, DATE '9999-12-31') >= CURRENT_DATE)
                """, Boolean.class, tenant, id))) {
            throw new BusinessRuleViolationException("SUBJECT_IN_USE", "This group has classes in the published timetable. Remove them from the timetable first.");
        }
        if (jdbc.update("UPDATE app.subject_group SET group_name=?, status=?, updated_by=? WHERE tenant_id=? AND subject_group_id=? AND row_version=?",
                name, status, actor.userAccountId(), tenant, id, LearningAccess.requireVersion(ifMatch)) == 0) throw LearningAccess.versionConflict();
        audit.record(new AuditEntry(AuditEventType.EDIT, "STRUCTURE_MANAGE", "SUBJECT_GROUP", id, (UUID) row.get("institutionId"),
                Map.of("status", row.get("status")), Map.of("status", status), 1, "N", "SUCCESS"));
        return one(tenant, id);
    }

    /** The group's students, and the other students of the class or semester who can be added. */
    @Transactional(readOnly = true)
    public Map<String, Object> members(UUID tenant, TenantPrincipal actor, UUID id) {
        managed(tenant, actor, id);
        List<Map<String, Object>> members = jdbc.queryForList("""
                SELECT gm.subject_group_member_id AS "memberId", e.enrollment_id AS "enrollmentId", st.full_name AS "studentName",
                       st.student_code AS "studentCode", sec.section_name AS "sectionName"
                  FROM app.subject_group_member gm
                  JOIN app.student_enrollment e ON e.tenant_id=gm.tenant_id AND e.enrollment_id=gm.enrollment_id
                  JOIN app.student_profile st ON st.tenant_id=e.tenant_id AND st.student_profile_id=e.student_profile_id
                  JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.section_id=e.section_id
                 WHERE gm.tenant_id=? AND gm.subject_group_id=? ORDER BY sec.section_name, st.full_name
                """, tenant, id);
        List<Map<String, Object>> candidates = jdbc.queryForList("""
                SELECT e.enrollment_id AS "enrollmentId", st.full_name AS "studentName", st.student_code AS "studentCode", sec.section_name AS "sectionName"
                """ + ELIGIBLE + """
                   AND NOT EXISTS (SELECT 1 FROM app.subject_group_member gm WHERE gm.tenant_id=g.tenant_id
                                      AND gm.subject_group_id=g.subject_group_id AND gm.enrollment_id=e.enrollment_id)
                 ORDER BY sec.section_name, st.full_name
                """, tenant, id);
        return Map.of("members", members, "candidates", candidates);
    }

    /** All or nothing: one student who does not belong refuses the whole request. */
    @Transactional
    public Map<String, Object> addMembers(UUID tenant, TenantPrincipal actor, UUID id, MembersRequest request) {
        Map<String, Object> row = managed(tenant, actor, id);
        if (!"ACTIVE".equals(row.get("status"))) throw new BusinessRuleViolationException("INVALID_STATUS_CHANGE", "This group is archived. Restore it first.");
        LinkedHashSet<UUID> wanted = new LinkedHashSet<>(request.enrollmentIds() == null ? List.of() : request.enrollmentIds());
        wanted.remove(null);
        if (wanted.isEmpty() || wanted.size() > 500) throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose 1 to 500 students.", "enrollmentIds");
        List<UUID> eligible = jdbc.query("SELECT e.enrollment_id" + "\n" + ELIGIBLE + " AND e.enrollment_id = ANY (?)",
                (rs, n) -> rs.getObject(1, UUID.class), tenant, id, wanted.toArray(new UUID[0]));
        if (eligible.size() != wanted.size()) {
            throw new BusinessRuleViolationException("STUDENT_NOT_ELIGIBLE", "Only current students of this class or semester can join the group. Reload the list and try again.", "enrollmentIds");
        }
        List<Object[]> rows = new ArrayList<>();
        for (UUID enrollment : wanted) {
            rows.add(new Object[] {tenant, UUID.randomUUID(), row.get("institutionId"), id, enrollment, actor.userAccountId(), actor.userAccountId()});
        }
        jdbc.batchUpdate("""
                INSERT INTO app.subject_group_member (tenant_id, subject_group_member_id, institution_id, subject_group_id, enrollment_id, created_by, updated_by)
                VALUES (?,?,?,?,?,?,?) ON CONFLICT (tenant_id, subject_group_id, enrollment_id) DO NOTHING
                """, rows);
        audit.record(new AuditEntry(AuditEventType.EDIT, "STRUCTURE_MANAGE", "SUBJECT_GROUP", id, (UUID) row.get("institutionId"), null,
                Map.of("membersAdded", wanted.size()), wanted.size(), "N", "SUCCESS"));
        return members(tenant, actor, id);
    }

    @Transactional
    public Map<String, Object> removeMember(UUID tenant, TenantPrincipal actor, UUID id, UUID memberId) {
        Map<String, Object> row = managed(tenant, actor, id);
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app.subject_group_member gm
                  JOIN app.attendance_session s ON s.tenant_id=gm.tenant_id AND s.subject_group_id=gm.subject_group_id
                  JOIN app.attendance_entry ae ON ae.tenant_id=s.tenant_id AND ae.attendance_session_id=s.attendance_session_id AND ae.enrollment_id=gm.enrollment_id
                 WHERE gm.tenant_id=? AND gm.subject_group_id=? AND gm.subject_group_member_id=?)
                """, Boolean.class, tenant, id, memberId))) {
            throw new BusinessRuleViolationException("SUBJECT_IN_USE", "This student already has attendance in this group, so they cannot be removed.");
        }
        if (jdbc.update("DELETE FROM app.subject_group_member WHERE tenant_id=? AND subject_group_id=? AND subject_group_member_id=?", tenant, id, memberId) == 0) {
            throw new ResourceNotFoundException("This student is not in the group.");
        }
        audit.record(new AuditEntry(AuditEventType.EDIT, "STRUCTURE_MANAGE", "SUBJECT_GROUP", id, (UUID) row.get("institutionId"), null,
                Map.of("membersRemoved", 1), 1, "N", "SUCCESS"));
        return members(tenant, actor, id);
    }

    /** Used when a teacher is given to a group: the group must be active and belong to this subject. */
    @Transactional(readOnly = true)
    public void requireActiveGroup(UUID tenant, UUID institution, UUID offering, UUID group) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app.subject_group WHERE tenant_id=? AND institution_id=? AND course_offering_id=? AND subject_group_id=? AND status='ACTIVE')
                """, Boolean.class, tenant, institution, offering, group))) {
            throw new BusinessRuleViolationException("REFERENCE_NOT_FOUND", "Choose an active group of this subject.", "subjectGroupId");
        }
    }

    private Map<String, Object> managed(UUID tenant, TenantPrincipal actor, UUID id) {
        access.requireStaff(actor);
        Map<String, Object> row = one(tenant, id);
        UUID institution = (UUID) row.get("institutionId");
        access.authorize(tenant, actor, "STRUCTURE_MANAGE", institution,
                access.offering(tenant, institution, (UUID) row.get("courseOfferingId")).departmentId());
        return row;
    }

    private void requireFreeName(UUID tenant, UUID offering, String name, UUID except) {
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app.subject_group WHERE tenant_id=? AND course_offering_id=? AND lower(group_name)=lower(?)
                                  AND subject_group_id IS DISTINCT FROM ?::uuid)
                """, Boolean.class, tenant, offering, name, except))) {
            throw new DuplicateResourceException("This subject already has a group with this name.");
        }
    }

    private static String name(String value) {
        String name = LearningAccess.clean(value);
        if (name == null || name.length() > 100) throw new BusinessRuleViolationException("VALIDATION_FAILED", "Enter a group name of 1 to 100 characters.", "groupName");
        return name;
    }

    private Map<String, Object> one(UUID tenant, UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList(SELECT + " WHERE g.tenant_id=? AND g.subject_group_id=?", tenant, id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Subject group not found.");
        return rows.get(0);
    }
}
