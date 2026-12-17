package com.edu360.api.institution;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

/**
 * WHAT: read-only counts that tell the school setup guide what is already set up for one institution.
 * HOW: a handful of small count queries for the current (or latest) academic session. Same permission as the
 * setup screens themselves (STRUCTURE_MANAGE), so nobody sees counts they could not open.
 * WHY: the guide needs one honest "what is done, what is next" answer instead of every screen guessing.
 */
@Service
public class SetupStatusService {

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;

    public SetupStatusService(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    /** Counts for the guide. Teacher "slots" are one subject in one section: needed = sections x subjects of their class. */
    public record SetupStatus(
            UUID academicSessionId,
            String sessionLabel,
            int sessions,
            int classes,
            int sections,
            int subjects,
            int classSubjects,
            int classesWithSubjects,
            int teacherSlotsNeeded,
            int teacherSlotsFilled,
            int classTeachersSet,
            int weeklyOffRules,
            int bellSchedules,
            int timetableSlots) {}

    @Transactional(readOnly = true)
    public SetupStatus status(RbacPrincipal principal, UUID institutionId) {
        permissions.authorize(principal, "STRUCTURE_MANAGE", scope(principal, institutionId), RbacTarget.NONE);
        UUID tenant = principal.tenantId();

        List<Map<String, Object>> sessionRows = jdbc.queryForList(
                "SELECT academic_session_id, session_label FROM app.academic_session WHERE tenant_id=? "
                        + "AND (institution_id=? OR institution_id IS NULL) "
                        + "ORDER BY (status='ACTIVE') DESC, start_date DESC LIMIT 1", tenant, institutionId);
        int sessions = count("SELECT count(*) FROM app.academic_session WHERE tenant_id=? AND (institution_id=? OR institution_id IS NULL)",
                tenant, institutionId);
        int classes = count("SELECT count(*) FROM app.school_class WHERE tenant_id=? AND institution_id=? AND status='ACTIVE'",
                tenant, institutionId);
        int subjects = count("SELECT count(*) FROM app.subject WHERE tenant_id=? AND institution_id=? AND status='ACTIVE'",
                tenant, institutionId);
        // Weekly off and half-day rules are not tied to an academic year: count those in force today or later.
        int weeklyOff = count("SELECT count(*) FROM app.weekly_off_rule WHERE tenant_id=? AND institution_id=? "
                + "AND (effective_to IS NULL OR effective_to >= current_date)", tenant, institutionId);
        if (sessionRows.isEmpty()) {
            return new SetupStatus(null, null, sessions, classes, 0, subjects, 0, 0, 0, 0, 0, weeklyOff, 0, 0);
        }
        UUID session = (UUID) sessionRows.get(0).get("academic_session_id");
        String label = (String) sessionRows.get(0).get("session_label");

        int sections = count("SELECT count(*) FROM app.section WHERE tenant_id=? AND institution_id=? AND academic_session_id=? "
                + "AND status='ACTIVE' AND class_id IS NOT NULL", tenant, institutionId, session);
        int classSubjects = count("SELECT count(*) FROM app.course_offering WHERE tenant_id=? AND institution_id=? "
                + "AND academic_session_id=? AND class_id IS NOT NULL", tenant, institutionId, session);
        int classesWithSubjects = count("SELECT count(DISTINCT class_id) FROM app.course_offering WHERE tenant_id=? AND institution_id=? "
                + "AND academic_session_id=? AND class_id IS NOT NULL", tenant, institutionId, session);
        int needed = count("SELECT count(*) FROM app.section s JOIN app.course_offering o ON o.tenant_id=s.tenant_id "
                + "AND o.class_id=s.class_id AND o.academic_session_id=s.academic_session_id "
                + "WHERE s.tenant_id=? AND s.institution_id=? AND s.academic_session_id=? AND s.status='ACTIVE'",
                tenant, institutionId, session);
        int filled = count("SELECT count(DISTINCT (a.section_id, a.course_offering_id)) FROM app.subject_allocation a "
                + "JOIN app.course_offering o ON o.tenant_id=a.tenant_id AND o.course_offering_id=a.course_offering_id "
                + "JOIN app.section s ON s.tenant_id=a.tenant_id AND s.section_id=a.section_id AND s.status='ACTIVE' "
                + "WHERE a.tenant_id=? AND a.institution_id=? AND a.status='ACTIVE' AND o.academic_session_id=?",
                tenant, institutionId, session);
        int classTeachers = count("SELECT count(DISTINCT c.section_id) FROM app.class_teacher_assignment c "
                + "JOIN app.section s ON s.tenant_id=c.tenant_id AND s.section_id=c.section_id AND s.status='ACTIVE' "
                + "WHERE c.tenant_id=? AND c.institution_id=? AND s.academic_session_id=? "
                + "AND (c.effective_to IS NULL OR c.effective_to >= current_date)", tenant, institutionId, session);
        int bell = count("SELECT count(*) FROM app.period_structure WHERE tenant_id=? AND institution_id=? AND academic_session_id=?",
                tenant, institutionId, session);
        int slots = count("SELECT count(*) FROM app.timetable_slot WHERE tenant_id=? AND institution_id=? AND academic_session_id=?",
                tenant, institutionId, session);

        return new SetupStatus(session, label, sessions, classes, sections, subjects, classSubjects, classesWithSubjects,
                needed, filled, classTeachers, weeklyOff, bell, slots);
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private RbacScope scope(RbacPrincipal principal, UUID institutionId) {
        return Objects.requireNonNullElse(permissions.targetScope(principal, institutionId, null), RbacScope.institution(institutionId));
    }
}
