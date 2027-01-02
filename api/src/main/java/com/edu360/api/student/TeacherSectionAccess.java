package com.edu360.api.student;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.tenant.TenantContext;

/**
 * WHAT: limits what a teacher role may read about students to the sections and subject groups they teach.
 * WHY (R-12, D2 limited-to "Own scope (teachers: own classes)"): the permission check alone works at
 * institution scope, so a class teacher of 5-A could read the 5-B roster and a 5-B student profile.
 *
 * RULES (owner decision 2026-12-02):
 * - CLASS_TEACHER: full profile of students in the section(s) they are class teacher of; basic details only
 *   for sections and subject groups they merely teach.
 * - SUBJECT_TEACHER, PROFESSOR, ASSOCIATE_PROFESSOR, ASSISTANT_PROFESSOR: basic details only, and only for
 *   the sections and subject groups they teach.
 * - Every other role (principal, admin, HR, accountant, office staff, librarian, HOD, ...) is not limited
 *   here and keeps today's access.
 * Anything outside the teacher's own list is refused with 403.
 */
@Component
public class TeacherSectionAccess {
    public enum Level { NONE, BASIC, FULL }

    static final Set<String> TEACHER_ROLES = Set.of(
            "CLASS_TEACHER", "SUBJECT_TEACHER", "PROFESSOR", "ASSOCIATE_PROFESSOR", "ASSISTANT_PROFESSOR");

    private final JdbcTemplate jdbc;

    public TeacherSectionAccess(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** True when the caller's active role is a teacher role that this class limits. */
    public boolean isRestricted() { return isRestricted(TenantContext.currentActiveRoleCode()); }

    public static boolean isRestricted(String activeRoleCode) {
        return activeRoleCode != null && TEACHER_ROLES.contains(activeRoleCode);
    }

    /** Sections the user is class teacher of today (section column or current class-teacher assignment). */
    public Set<UUID> classTeacherSections(UUID tenantId, UUID userId) {
        Set<UUID> ids = new HashSet<>(jdbc.query(
                "SELECT section_id FROM app.section WHERE tenant_id=? AND class_teacher_user_id=?",
                (rs, n) -> rs.getObject(1, UUID.class), tenantId, userId));
        ids.addAll(jdbc.query("""
                SELECT cta.section_id FROM app.class_teacher_assignment cta
                  JOIN app.staff_assignment sa ON sa.tenant_id=cta.tenant_id AND sa.staff_assignment_id=cta.staff_assignment_id
                  JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                 WHERE cta.tenant_id=? AND sp.user_account_id=? AND sa.status='ACTIVE'
                   AND cta.effective_from<=CURRENT_DATE AND (cta.effective_to IS NULL OR cta.effective_to>=CURRENT_DATE)
                """, (rs, n) -> rs.getObject(1, UUID.class), tenantId, userId));
        return ids;
    }

    /** Sections the user teaches through an active subject allocation. */
    public Set<UUID> teachingSections(UUID tenantId, UUID userId) {
        return new HashSet<>(jdbc.query("""
                SELECT DISTINCT al.section_id FROM app.subject_allocation al
                  JOIN app.staff_assignment sa ON sa.tenant_id=al.tenant_id AND sa.staff_assignment_id=al.staff_assignment_id
                  JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                 WHERE al.tenant_id=? AND sp.user_account_id=? AND al.status='ACTIVE' AND sa.status='ACTIVE'
                   AND al.section_id IS NOT NULL
                """, (rs, n) -> rs.getObject(1, UUID.class), tenantId, userId));
    }

    /** Subject groups the user teaches through an active subject allocation. */
    public Set<UUID> teachingGroups(UUID tenantId, UUID userId) {
        return new HashSet<>(jdbc.query("""
                SELECT DISTINCT al.subject_group_id FROM app.subject_allocation al
                  JOIN app.staff_assignment sa ON sa.tenant_id=al.tenant_id AND sa.staff_assignment_id=al.staff_assignment_id
                  JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                 WHERE al.tenant_id=? AND sp.user_account_id=? AND al.status='ACTIVE' AND sa.status='ACTIVE'
                   AND al.subject_group_id IS NOT NULL
                """, (rs, n) -> rs.getObject(1, UUID.class), tenantId, userId));
    }

    /** Level the caller has on one section. Unrestricted roles always get FULL. */
    public Level sectionLevel(UUID tenantId, UUID userId, UUID sectionId) {
        String role = TenantContext.currentActiveRoleCode();
        if (!isRestricted(role)) return Level.FULL;
        if ("CLASS_TEACHER".equals(role) && classTeacherSections(tenantId, userId).contains(sectionId)) return Level.FULL;
        return teachingSections(tenantId, userId).contains(sectionId) ? Level.BASIC : Level.NONE;
    }

    /** 403 unless the caller may see this section's roster. */
    public void requireSection(UUID tenantId, UUID userId, UUID sectionId) {
        if (sectionLevel(tenantId, userId, sectionId) == Level.NONE) throw denied();
    }

    /** 403 unless the caller may see this subject group's roster. */
    public void requireGroup(UUID tenantId, UUID userId, UUID groupId) {
        if (!isRestricted()) return;
        if (!teachingGroups(tenantId, userId).contains(groupId)) throw denied();
    }

    /** Level the caller has on one student, from the student's current enrolment(s). */
    public Level studentLevel(UUID tenantId, UUID userId, UUID studentProfileId) {
        String role = TenantContext.currentActiveRoleCode();
        if (!isRestricted(role)) return Level.FULL;
        Set<UUID> full = "CLASS_TEACHER".equals(role) ? classTeacherSections(tenantId, userId) : Set.of();
        Set<UUID> basic = teachingSections(tenantId, userId);
        Set<UUID> groups = teachingGroups(tenantId, userId);
        List<UUID> sections = jdbc.query("""
                SELECT e.section_id FROM app.student_enrollment e
                 WHERE e.tenant_id=? AND e.student_profile_id=? AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                   AND e.section_id IS NOT NULL
                """, (rs, n) -> rs.getObject(1, UUID.class), tenantId, studentProfileId);
        for (UUID s : sections) if (full.contains(s)) return Level.FULL;
        for (UUID s : sections) if (basic.contains(s)) return Level.BASIC;
        if (!groups.isEmpty()) {
            Integer hit = jdbc.queryForObject("""
                    SELECT count(*) FROM app.subject_group_member gm
                      JOIN app.student_enrollment e ON e.tenant_id=gm.tenant_id AND e.enrollment_id=gm.enrollment_id
                     WHERE gm.tenant_id=? AND e.student_profile_id=? AND gm.subject_group_id = ANY (?)
                    """, Integer.class, tenantId, studentProfileId, groups.toArray(new UUID[0]));
            if (hit != null && hit > 0) return Level.BASIC;
        }
        return Level.NONE;
    }

    /** 403 unless the caller may see this student at all; returns the level. */
    public Level requireStudent(UUID tenantId, UUID userId, UUID studentProfileId) {
        Level level = studentLevel(tenantId, userId, studentProfileId);
        if (level == Level.NONE) throw denied();
        return level;
    }

    /** Level on the student behind one enrolment (used by attendance percentage reads). */
    public void requireEnrollment(UUID tenantId, UUID userId, UUID institutionId, UUID enrollmentId) {
        if (!isRestricted()) return;
        UUID student = jdbc.query("SELECT student_profile_id FROM app.student_enrollment WHERE tenant_id=? AND institution_id=? AND enrollment_id=?",
                rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, institutionId, enrollmentId);
        if (student == null) throw denied();
        requireStudent(tenantId, userId, student);
    }

    /** Section ids and group ids whose students a restricted caller may list (empty sets mean nothing). */
    public Set<UUID> listableSections(UUID tenantId, UUID userId) {
        Set<UUID> ids = new HashSet<>(teachingSections(tenantId, userId));
        if ("CLASS_TEACHER".equals(TenantContext.currentActiveRoleCode())) ids.addAll(classTeacherSections(tenantId, userId));
        return ids;
    }

    private static UnauthorizedException denied() {
        return new UnauthorizedException("You can only see the students of the classes you teach.");
    }
}
