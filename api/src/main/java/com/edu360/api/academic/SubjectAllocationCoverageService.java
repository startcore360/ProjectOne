package com.edu360.api.academic;

import com.edu360.api.academic.SubjectAllocationCoverageResponse.OtherAllocation;
import com.edu360.api.academic.SubjectAllocationCoverageResponse.Row;
import com.edu360.api.academic.SubjectAllocationCoverageResponse.Teacher;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.institution.OfferingDepartmentResolver;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.UserRoleAssignment;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * WHAT: the "who teaches what" view behind the Subject allocations tab: every active class section x every subject
 * offered to its class, with the teacher(s) on it or none, plus any other active allocations, all with names.
 * HOW: two read-only queries for one institution and academic year. The year defaults to the one the setup guide
 * uses (the ACTIVE session first, else the latest), and the slots match {@code SetupStatusService}'s
 * "teacher slots", so "Not assigned" here equals the guide's "X of Y filled" gap.
 * WHY: the list endpoint returns only IDs, and it cannot show what is missing, which is what the school needs.
 * Permission is the same as listing allocations (SUBJECT_ALLOCATE); an HOD (department-scoped role) sees only
 * offerings of their own department (A-05), like {@code SubjectAllocationService#listAllocations}.
 */
@Service
public class SubjectAllocationCoverageService {

    private static final String ACTION = "SUBJECT_ALLOCATE";

    private static final String SESSION_SQL =
            "SELECT academic_session_id, session_label FROM app.academic_session WHERE tenant_id=? "
                    + "AND (institution_id=? OR institution_id IS NULL) ";

    /** One line per slot, or per (slot x active allocation) when a slot has teachers. */
    static final String SLOT_SQL =
            "SELECT s.section_id, s.section_name, c.class_id, c.class_name, "
                    + "o.course_offering_id, sub.subject_id, sub.subject_code, sub.subject_name, "
                    + "a.subject_allocation_id, a.staff_assignment_id, sp.full_name, sp.staff_code, "
                    + "(sa.status = 'ACTIVE' AND sp.employment_status = 'ACTIVE') AS teacher_active "
                    + "FROM app.section s "
                    + "JOIN app.school_class c ON c.tenant_id = s.tenant_id AND c.class_id = s.class_id "
                    + "JOIN app.course_offering o ON o.tenant_id = s.tenant_id AND o.class_id = s.class_id "
                    + "  AND o.academic_session_id = s.academic_session_id "
                    + "JOIN app.subject sub ON sub.tenant_id = o.tenant_id AND sub.subject_id = o.subject_id "
                    + "LEFT JOIN app.subject_allocation a ON a.tenant_id = s.tenant_id AND a.section_id = s.section_id "
                    + "  AND a.course_offering_id = o.course_offering_id AND a.status = 'ACTIVE' "
                    + "LEFT JOIN app.staff_assignment sa ON sa.tenant_id = a.tenant_id "
                    + "  AND sa.staff_assignment_id = a.staff_assignment_id "
                    + "LEFT JOIN app.staff_profile sp ON sp.tenant_id = sa.tenant_id AND sp.staff_profile_id = sa.staff_profile_id "
                    + "WHERE s.tenant_id = ? AND s.institution_id = ? AND s.academic_session_id = ? AND s.status = 'ACTIVE' "
                    + "ORDER BY c.display_order, c.class_name, s.section_name, sub.subject_name, sp.full_name";

    /** Active allocations of this year that are not one of the slots above. */
    static final String OTHER_SQL =
            "SELECT a.subject_allocation_id, a.course_offering_id, a.section_id, a.subject_group_id, a.staff_assignment_id, "
                    + "sub.subject_code, sub.subject_name, cls.class_name, sec.section_name, sp.full_name, sp.staff_code, "
                    + "(sa.status = 'ACTIVE' AND sp.employment_status = 'ACTIVE') AS teacher_active "
                    + "FROM app.subject_allocation a "
                    + "JOIN app.course_offering o ON o.tenant_id = a.tenant_id AND o.course_offering_id = a.course_offering_id "
                    + "JOIN app.subject sub ON sub.tenant_id = o.tenant_id AND sub.subject_id = o.subject_id "
                    + "LEFT JOIN app.school_class cls ON cls.tenant_id = o.tenant_id AND cls.class_id = o.class_id "
                    + "LEFT JOIN app.section sec ON sec.tenant_id = a.tenant_id AND sec.section_id = a.section_id "
                    + "LEFT JOIN app.staff_assignment sa ON sa.tenant_id = a.tenant_id "
                    + "  AND sa.staff_assignment_id = a.staff_assignment_id "
                    + "LEFT JOIN app.staff_profile sp ON sp.tenant_id = sa.tenant_id AND sp.staff_profile_id = sa.staff_profile_id "
                    + "WHERE a.tenant_id = ? AND a.institution_id = ? AND a.status = 'ACTIVE' AND o.academic_session_id = ? "
                    + "AND NOT COALESCE(sec.status = 'ACTIVE' AND sec.class_id = o.class_id "
                    + "  AND sec.academic_session_id = o.academic_session_id, false) "
                    + "ORDER BY sub.subject_name, cls.class_name, sec.section_name";

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private OfferingDepartmentResolver offeringDepartmentResolver;

    public SubjectAllocationCoverageService(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    @Autowired(required = false)
    public void setOfferingDepartmentResolver(OfferingDepartmentResolver resolver) {
        this.offeringDepartmentResolver = resolver;
    }

    @Transactional(readOnly = true)
    public SubjectAllocationCoverageResponse coverage(
            UUID tenantId, UUID userAccountId, UUID institutionId, UUID academicSessionId) {
        RbacPrincipal rbac = new RbacPrincipal(tenantId, userAccountId);
        UserRoleAssignment active = permissions.activeAssignment(rbac).orElse(null);
        Predicate<UUID> offeringVisible;
        UUID institution;
        if (active != null && active.getScopeType() == ScopeType.DEPARTMENT) {
            // A-05: an HOD works at their own department of their own institution, whatever was asked for.
            permissions.authorize(rbac, ACTION, PermissionEvaluatorService.scopeOf(active), RbacTarget.NONE);
            institution = active.getInstitutionId();
            UUID department = active.getDepartmentId();
            Map<UUID, Optional<UUID>> cache = new HashMap<>();
            offeringVisible = offeringId -> department != null && department.equals(cache
                    .computeIfAbsent(offeringId, id -> departmentOf(tenantId, id)).orElse(null));
        } else {
            if (institutionId == null) {
                throw new IllegalArgumentException("institutionId is required.");
            }
            permissions.authorize(rbac, ACTION, scopeFor(rbac, institutionId), RbacTarget.NONE);
            institution = institutionId;
            offeringVisible = offeringId -> true;
        }

        Map<String, Object> session = findSession(tenantId, institution, academicSessionId);
        if (session == null) {
            return new SubjectAllocationCoverageResponse(null, null, 0, 0, List.of(), List.of());
        }
        UUID sessionId = (UUID) session.get("academic_session_id");
        String label = (String) session.get("session_label");

        List<Row> rows = slots(jdbc.queryForList(SLOT_SQL, tenantId, institution, sessionId), offeringVisible);
        List<OtherAllocation> others = jdbc.queryForList(OTHER_SQL, tenantId, institution, sessionId).stream()
                .filter(r -> offeringVisible.test((UUID) r.get("course_offering_id")))
                .map(SubjectAllocationCoverageService::other)
                .toList();
        int filled = (int) rows.stream().filter(Row::assigned).count();
        return new SubjectAllocationCoverageResponse(sessionId, label, rows.size(), filled, rows, others);
    }

    private Map<String, Object> findSession(UUID tenantId, UUID institutionId, UUID academicSessionId) {
        List<Map<String, Object>> found = academicSessionId == null
                ? jdbc.queryForList(SESSION_SQL + "ORDER BY (status='ACTIVE') DESC, start_date DESC LIMIT 1",
                        tenantId, institutionId)
                : jdbc.queryForList(SESSION_SQL + "AND academic_session_id=?", tenantId, institutionId, academicSessionId);
        if (found.isEmpty()) {
            if (academicSessionId != null) {
                throw new ResourceNotFoundException("Academic year not found for this institution.");
            }
            return null;
        }
        return found.get(0);
    }

    /** Folds one-line-per-allocation results into one row per slot, keeping the query's order. */
    static List<Row> slots(List<Map<String, Object>> lines, Predicate<UUID> offeringVisible) {
        Map<String, Row> bySlot = new LinkedHashMap<>();
        for (Map<String, Object> line : lines) {
            UUID offeringId = (UUID) line.get("course_offering_id");
            if (!offeringVisible.test(offeringId)) continue;
            String key = line.get("section_id") + "|" + offeringId;
            Row row = bySlot.computeIfAbsent(key, k -> new Row(
                    (UUID) line.get("class_id"),
                    (String) line.get("class_name"),
                    (UUID) line.get("section_id"),
                    (String) line.get("section_name"),
                    offeringId,
                    (UUID) line.get("subject_id"),
                    (String) line.get("subject_code"),
                    (String) line.get("subject_name"),
                    false,
                    new ArrayList<>()));
            if (line.get("subject_allocation_id") != null) {
                row.teachers().add(teacher(line));
            }
        }
        return bySlot.values().stream()
                .map(r -> new Row(r.classId(), r.className(), r.sectionId(), r.sectionName(), r.courseOfferingId(),
                        r.subjectId(), r.subjectCode(), r.subjectName(), !r.teachers().isEmpty(), List.copyOf(r.teachers())))
                .toList();
    }

    private static OtherAllocation other(Map<String, Object> line) {
        return new OtherAllocation(
                (UUID) line.get("subject_allocation_id"),
                (UUID) line.get("course_offering_id"),
                (String) line.get("subject_code"),
                (String) line.get("subject_name"),
                (String) line.get("class_name"),
                (UUID) line.get("section_id"),
                (String) line.get("section_name"),
                (UUID) line.get("subject_group_id"),
                teacher(line));
    }

    private static Teacher teacher(Map<String, Object> line) {
        return new Teacher(
                (UUID) line.get("subject_allocation_id"),
                (UUID) line.get("staff_assignment_id"),
                (String) line.get("full_name"),
                (String) line.get("staff_code"),
                Boolean.TRUE.equals(line.get("teacher_active")));
    }

    private Optional<UUID> departmentOf(UUID tenantId, UUID courseOfferingId) {
        return offeringDepartmentResolver == null ? Optional.empty()
                : offeringDepartmentResolver.departmentOf(tenantId, courseOfferingId);
    }

    private RbacScope scopeFor(RbacPrincipal rbac, UUID institutionId) {
        return Objects.requireNonNullElse(
                permissions.targetScope(rbac, institutionId, null), RbacScope.institution(institutionId));
    }
}
