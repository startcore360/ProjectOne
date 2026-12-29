package com.edu360.api.learning;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import com.edu360.api.tenant.TenantContext;

/**
 * School homework status (MD-04, D5 markHomeworkStatus): the teacher marks each student Completed, Pending or Not
 * submitted, with an optional remark the family can read. School classes only; college students hand work in online.
 */
@Service
public class HomeworkStatusService {
    static final Set<String> STATUSES = Set.of("COMPLETED", "PENDING", "NOT_SUBMITTED");

    private final JdbcTemplate jdbc;
    private final LearningAccess access;
    private final TeacherSectionAccess teachers;
    private final AuditLogService audit;

    public HomeworkStatusService(JdbcTemplate jdbc, LearningAccess access, TeacherSectionAccess teachers, AuditLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.teachers = teachers;
        this.audit = audit;
    }

    public record Item(UUID enrollmentId, String status, String teacherRemark) {}
    public record Batch(List<Item> items) {}

    @Transactional(readOnly = true)
    public Map<String, Object> list(UUID tenant, TenantPrincipal actor, UUID assignment) {
        return sheet(tenant, markable(tenant, actor, assignment), assignment);
    }

    @Transactional
    public Map<String, Object> mark(UUID tenant, TenantPrincipal actor, UUID assignment, Batch batch) {
        Map<String, Object> work = markable(tenant, actor, assignment);
        List<Item> items = batch == null || batch.items() == null ? List.of() : batch.items();
        if (items.isEmpty() || items.size() > 500) throw new BusinessRuleViolationException("VALIDATION_FAILED", "Mark 1 to 500 students at a time.", "items");
        Set<UUID> current = new HashSet<>(jdbc.query("""
                SELECT enrollment_id FROM app.student_enrollment
                 WHERE tenant_id=? AND section_id=? AND outcome='IN_PROGRESS' AND ended_on IS NULL
                """, (rs, n) -> rs.getObject(1, UUID.class), tenant, work.get("section_id")));
        Set<UUID> seen = new HashSet<>();
        List<Object[]> rows = new ArrayList<>();
        for (Item item : items) {
            String remark = LearningAccess.clean(item.teacherRemark());
            if (item.status() == null || !STATUSES.contains(item.status())) {
                throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose Completed, Pending or Not submitted for each student.", "items");
            }
            if (remark != null && remark.length() > 1000) throw new BusinessRuleViolationException("VALIDATION_FAILED", "A remark can have at most 1000 characters.", "items");
            if (item.enrollmentId() == null || !current.contains(item.enrollmentId())) {
                throw new BusinessRuleViolationException("REFERENCE_NOT_FOUND", "A student is no longer in this class. Reload the list and try again.", "items");
            }
            if (!seen.add(item.enrollmentId())) throw new BusinessRuleViolationException("VALIDATION_FAILED", "A student is in the list twice.", "items");
            rows.add(new Object[] {tenant, UUID.randomUUID(), work.get("institution_id"), assignment, item.enrollmentId(), item.status(), remark,
                    actor.userAccountId(), actor.userAccountId(), actor.userAccountId()});
        }
        jdbc.batchUpdate("""
                INSERT INTO app.homework_status (tenant_id, homework_status_id, institution_id, assignment_id, enrollment_id, status,
                    teacher_remark, marked_by, created_by, updated_by) VALUES (?,?,?,?,?,?,?,?,?,?)
                ON CONFLICT (tenant_id, assignment_id, enrollment_id) DO UPDATE
                   SET status=EXCLUDED.status, teacher_remark=EXCLUDED.teacher_remark, marked_by=EXCLUDED.marked_by, marked_at=now(), updated_by=EXCLUDED.updated_by
                 WHERE (homework_status.status, homework_status.teacher_remark) IS DISTINCT FROM (EXCLUDED.status, EXCLUDED.teacher_remark)
                """, rows);
        audit.record(new AuditEntry(AuditEventType.EDIT, "HOMEWORK_STATUS_MARK", "ASSIGNMENT", assignment, (UUID) work.get("institution_id"),
                null, Map.of("studentsMarked", rows.size()), rows.size(), "N", "SUCCESS"));
        return sheet(tenant, work, assignment);
    }

    /** D2 "Own classes": the teacher who set the work, a teacher of this subject in this class, or its class teacher. */
    private Map<String, Object> markable(UUID tenant, TenantPrincipal actor, UUID assignment) {
        access.requireStaff(actor);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT a.institution_id, a.section_id, a.course_offering_id, a.teacher_user_id, a.title, a.status, a.due_at, sec.class_id
                  FROM app.assignment a JOIN app.section sec ON sec.tenant_id=a.tenant_id AND sec.section_id=a.section_id
                 WHERE a.tenant_id=? AND a.assignment_id=?
                """, tenant, assignment);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Homework not found.");
        Map<String, Object> work = rows.get(0);
        access.authorize(tenant, actor, "HOMEWORK_STATUS_MARK", (UUID) work.get("institution_id"), null);
        UUID user = actor.userAccountId();
        boolean own = user.equals(work.get("teacher_user_id"))
                || ("CLASS_TEACHER".equals(TenantContext.currentActiveRoleCode()) && teachers.classTeacherSections(tenant, user).contains(work.get("section_id")))
                || Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM app.subject_allocation al
                      JOIN app.staff_assignment sa ON sa.tenant_id=al.tenant_id AND sa.staff_assignment_id=al.staff_assignment_id
                      JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                     WHERE al.tenant_id=? AND al.section_id=? AND al.course_offering_id=? AND sp.user_account_id=? AND al.status='ACTIVE' AND sa.status='ACTIVE')
                    """, Boolean.class, tenant, work.get("section_id"), work.get("course_offering_id"), user));
        if (!own) throw new ResourceNotFoundException("Homework not found.");
        if (work.get("class_id") == null) {
            throw new BusinessRuleViolationException("HOMEWORK_SCHOOL_ONLY", "Homework status is for school classes. College students hand in their work online.");
        }
        if (!List.of("PUBLISHED", "CLOSED").contains(String.valueOf(work.get("status")))) {
            throw new BusinessRuleViolationException("ASSIGNMENT_STATUS_INVALID", "Publish the homework before marking it.");
        }
        return work;
    }

    private Map<String, Object> sheet(UUID tenant, Map<String, Object> work, UUID assignment) {
        return Map.of("assignmentId", assignment, "title", work.get("title"), "items", jdbc.queryForList("""
                SELECT e.enrollment_id AS "enrollmentId", st.full_name AS "studentName", st.student_code AS "studentCode", e.roll_number AS "rollNumber",
                       hs.status AS "status", hs.teacher_remark AS "teacherRemark", hs.marked_at AS "markedAt"
                  FROM app.student_enrollment e
                  JOIN app.student_profile st ON st.tenant_id=e.tenant_id AND st.student_profile_id=e.student_profile_id
                  LEFT JOIN app.homework_status hs ON hs.tenant_id=e.tenant_id AND hs.enrollment_id=e.enrollment_id AND hs.assignment_id=?
                 WHERE e.tenant_id=? AND e.section_id=? AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                 ORDER BY st.full_name
                """, assignment, tenant, work.get("section_id")));
    }
}
