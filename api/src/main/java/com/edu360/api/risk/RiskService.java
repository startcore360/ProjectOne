package com.edu360.api.risk;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.guardian.GuardianChildReadGuard;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.UserType;
import com.edu360.api.learning.LearningAccess;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.student.TeacherSectionAccess;

/**
 * What people see and do with the risk flags (D1 7.7, D2 170 to 173).
 *
 * WHO SEES WHAT: a teacher sees the students of the classes and groups they teach, are class teacher of or mentor; an HOD
 * the department; Principal, Admin and Management the institution. A family sees only its own student, and of the remarks
 * only the shared ones (UD-57). A school student sees nothing: the family is told through the parents.
 */
@Service
public class RiskService {
    static final Set<String> LEVELS = Set.of("AT_RISK", "WARNING", "CRITICAL", "ALL");
    static final Map<String, String> REASONS = Map.of(
            "LOW_ATTENDANCE", "f.attendance_level<>'NORMAL'",
            "ABSENT_IN_A_ROW", "f.continuous_absence",
            "LOW_MARKS", "f.low_marks",
            "MISSED_ASSIGNMENTS", "f.missed_assignments_30d>=:missedLimit");
    private static final int MAX_REMARK = 1000;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final LearningAccess access;
    private final TeacherSectionAccess teachers;
    private final PermissionEvaluatorService permissions;
    private final GuardianChildReadGuard guardians;
    private final RiskThresholds thresholds;
    private final AuditLogService audit;

    public RiskService(JdbcTemplate jdbc, LearningAccess access, TeacherSectionAccess teachers, PermissionEvaluatorService permissions,
            GuardianChildReadGuard guardians, RiskThresholds thresholds, AuditLogService audit) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
        this.access = access;
        this.teachers = teachers;
        this.permissions = permissions;
        this.guardians = guardians;
        this.thresholds = thresholds;
        this.audit = audit;
    }

    public record RemarkRequest(String remark, Boolean shareWithFamily) {}

    // ---------------------------------------------------------------- limits

    @Transactional(readOnly = true)
    public Map<String, Object> limits(UUID tenant, TenantPrincipal actor, UUID institution) {
        access.requireStaff(actor);
        access.authorize(tenant, actor, "RISK_THRESHOLDS_SET", institution, null);
        requireInstitution(tenant, institution);
        return limitsView(thresholds.read(tenant, institution));
    }

    @Transactional
    public Map<String, Object> saveLimits(UUID tenant, TenantPrincipal actor, UUID institution, RiskThresholds.Limits next) {
        access.requireStaff(actor);
        access.authorize(tenant, actor, "RISK_THRESHOLDS_SET", institution, null);
        requireInstitution(tenant, institution);
        RiskThresholds.check(next);
        RiskThresholds.Limits before = thresholds.read(tenant, institution);
        // Nothing is recalculated here: the minute sweep sees the new limits, so saving stays quick for a large school.
        List<String> changed = thresholds.save(tenant, institution, next, actor.userAccountId());
        if (!changed.isEmpty()) {
            audit.record(new AuditEntry(AuditEventType.EDIT, "RISK_THRESHOLDS_SET", "RISK_THRESHOLDS", institution, institution,
                    limitsView(before), limitsView(next), 1, "N", "SUCCESS"));
        }
        return limitsView(thresholds.read(tenant, institution));
    }

    private static Map<String, Object> limitsView(RiskThresholds.Limits limits) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("warningPercent", limits.warningPercent());
        view.put("criticalPercent", limits.criticalPercent());
        view.put("absentDays", limits.absentDays());
        view.put("missedAssignments", limits.missedAssignments());
        return view;
    }

    // ---------------------------------------------------------------- list

    @Transactional(readOnly = true)
    public Map<String, Object> list(UUID tenant, TenantPrincipal actor, UUID institution, String level, UUID section, String reason,
            int page, int size) {
        String wanted = level == null || level.isBlank() ? "AT_RISK" : level;
        if (!LEVELS.contains(wanted)) throw new BusinessRuleViolationException("INVALID_QUERY", "Choose a level from the list.", "level");
        String why = LearningAccess.clean(reason);
        if (why != null && !REASONS.containsKey(why)) throw new BusinessRuleViolationException("INVALID_QUERY", "Choose a reason from the list.", "reason");
        if (page < 0 || size < 1 || size > 100) throw new BusinessRuleViolationException("INVALID_QUERY", "Show 1 to 100 students per page.", "size");

        MapSqlParameterSource p = new MapSqlParameterSource();
        String scope = scope(tenant, actor, institution, p);
        RiskThresholds.Limits limits = thresholds.read(tenant, institution);
        p.addValue("missedLimit", limits.missedAssignments()).addValue("section", section).addValue("limit", size).addValue("offset", (long) page * size);
        String filters = (section == null ? "" : " AND e.section_id=:section") + (why == null ? "" : " AND " + REASONS.get(why));

        Map<String, Object> counts = named.queryForMap("""
                SELECT count(*) AS "all", count(*) FILTER (WHERE f.academic_risk) AS "atRisk",
                       count(*) FILTER (WHERE f.attendance_level='CRITICAL') AS "critical",
                       count(*) FILTER (WHERE f.attendance_level='WARNING') AS "warning"
                """ + FROM + scope + filters, p);
        String levelFilter = switch (wanted) {
            case "AT_RISK" -> " AND f.academic_risk";
            case "WARNING", "CRITICAL" -> " AND f.attendance_level='" + wanted + "'";
            default -> "";
        };
        List<Map<String, Object>> items = named.query(ROW + FROM + scope + filters + levelFilter + """
                 ORDER BY CASE f.attendance_level WHEN 'CRITICAL' THEN 0 WHEN 'WARNING' THEN 1 ELSE 2 END, f.academic_risk DESC,
                          f.attendance_percent NULLS LAST, sp.full_name, e.enrollment_id
                 LIMIT :limit OFFSET :offset
                """, p, row(limits.missedAssignments()));

        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("items", items);
        answer.put("page", page);
        answer.put("size", size);
        answer.put("total", counts.get(switch (wanted) { case "AT_RISK" -> "atRisk"; case "WARNING" -> "warning"; case "CRITICAL" -> "critical"; default -> "all"; }));
        answer.put("counts", counts);
        answer.put("limits", limitsView(limits));
        answer.put("canAddRemark", access.holds(tenant, actor, "RISK_REMARK_ADD", institution));
        return answer;
    }

    /** The classes the caller may choose in the filter: only those with a current student in their own scope. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> classes(UUID tenant, TenantPrincipal actor, UUID institution) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        String scope = scope(tenant, actor, institution, p);
        return named.queryForList("""
                SELECT DISTINCT e.section_id AS "sectionId", concat_ws(' - ', COALESCE(sc.class_name, sem.label), sec.section_name) AS "className",
                       COALESCE(sc.display_order, sem.semester_number::int, 0) AS "displayOrder"
                """ + FROM + scope + " ORDER BY \"displayOrder\", \"className\"", p);
    }

    /** Checks the permission, fills the parameters and returns the WHERE part that limits a query to the caller's students. */
    private String scope(UUID tenant, TenantPrincipal actor, UUID institution, MapSqlParameterSource p) {
        UUID department = access.authorizeList(tenant, actor, institution, "RISK_LIST_VIEW");
        requireInstitution(tenant, institution);
        p.addValue("tenant", tenant).addValue("institution", institution);
        String where = " WHERE f.tenant_id=:tenant AND f.institution_id=:institution AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL";
        if (department != null) {
            p.addValue("department", department);
            where += " AND pr.department_id=:department";
        }
        if (teachers.isRestricted()) {
            p.addValue("sections", ownSections(tenant, actor.userAccountId()).toArray(new UUID[0]));
            p.addValue("groups", teachers.teachingGroups(tenant, actor.userAccountId()).toArray(new UUID[0]));
            where += """
                     AND (e.section_id = ANY (:sections) OR EXISTS (SELECT 1 FROM app.subject_group_member gm
                           WHERE gm.tenant_id=e.tenant_id AND gm.enrollment_id=e.enrollment_id AND gm.subject_group_id = ANY (:groups)))
                    """;
        }
        return where;
    }

    /** Sections the teacher teaches, is class teacher of, or mentors today. */
    private Set<UUID> ownSections(UUID tenant, UUID user) {
        Set<UUID> sections = new HashSet<>(teachers.listableSections(tenant, user));
        sections.addAll(jdbc.query("""
                SELECT ma.section_id FROM app.mentor_assignment ma
                  JOIN app.staff_assignment sa ON sa.tenant_id=ma.tenant_id AND sa.staff_assignment_id=ma.staff_assignment_id
                  JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                 WHERE ma.tenant_id=? AND sp.user_account_id=? AND sa.status='ACTIVE'
                   AND ma.effective_from<=CURRENT_DATE AND (ma.effective_to IS NULL OR ma.effective_to>=CURRENT_DATE)
                """, (rs, n) -> rs.getObject(1, UUID.class), tenant, user));
        return sections;
    }

    // ---------------------------------------------------------------- one student and the remarks

    @Transactional(readOnly = true)
    public Map<String, Object> student(UUID tenant, TenantPrincipal actor, UUID institution, UUID enrollment) {
        Map<String, Object> row = visibleStudent(tenant, actor, institution, enrollment);
        Map<String, Object> answer = new LinkedHashMap<>(row);
        answer.put("remarks", remarks(tenant, enrollment, false));
        answer.put("canAddRemark", Boolean.TRUE.equals(row.get("academicRisk")) && access.holds(tenant, actor, "RISK_REMARK_ADD", institution));
        return answer;
    }

    @Transactional
    public Map<String, Object> addRemark(UUID tenant, TenantPrincipal actor, UUID institution, UUID enrollment, RemarkRequest request) {
        Map<String, Object> student = visibleStudent(tenant, actor, institution, enrollment);
        access.authorize(tenant, actor, "RISK_REMARK_ADD", institution, (UUID) student.get("departmentId"));
        String text = LearningAccess.clean(request == null ? null : request.remark());
        if (text == null) throw new BusinessRuleViolationException("VALIDATION_FAILED", "Write a remark.", "remark");
        if (text.length() > MAX_REMARK) throw new BusinessRuleViolationException("VALIDATION_FAILED", "A remark can have at most 1000 characters.", "remark");
        if (!Boolean.TRUE.equals(student.get("academicRisk"))) {
            throw new BusinessRuleViolationException("STUDENT_NOT_AT_RISK", "This student is no longer at risk, so a remark cannot be added. Reload the list.");
        }
        boolean shared = Boolean.TRUE.equals(request.shareWithFamily());
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.risk_remark (tenant_id,risk_remark_id,institution_id,enrollment_id,remark,shared_with_family,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?)
                """, tenant, id, institution, enrollment, text, shared, actor.userAccountId(), actor.userAccountId());
        // The words themselves stay out of the audit log: it is read by people who may not see the student.
        audit.record(new AuditEntry(AuditEventType.EDIT, "RISK_REMARK_ADD", "RISK_REMARK", id, institution, null,
                Map.of("enrollmentId", enrollment.toString(), "sharedWithFamily", shared), 1, "N", "SUCCESS"));
        return student(tenant, actor, institution, enrollment);
    }

    /** The student when it is in the caller's own scope; otherwise "not found", so nobody learns that the student is flagged. */
    private Map<String, Object> visibleStudent(UUID tenant, TenantPrincipal actor, UUID institution, UUID enrollment) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        String scope = scope(tenant, actor, institution, p);
        p.addValue("enrollment", enrollment);
        List<Map<String, Object>> rows = named.query(ROW + FROM + scope + " AND e.enrollment_id=:enrollment", p,
                row(thresholds.read(tenant, institution).missedAssignments()));
        if (rows.isEmpty()) throw new ResourceNotFoundException("This student was not found among your students.");
        return rows.get(0);
    }

    private List<Map<String, Object>> remarks(UUID tenant, UUID enrollment, boolean family) {
        return jdbc.query("""
                SELECT r.risk_remark_id, r.remark, r.shared_with_family, r.created_at, u.display_name
                  FROM app.risk_remark r LEFT JOIN app.user_account u ON u.tenant_id=r.tenant_id AND u.user_account_id=r.created_by
                 WHERE r.tenant_id=? AND r.enrollment_id=? AND (r.shared_with_family OR NOT ?)
                 ORDER BY r.created_at DESC, r.risk_remark_id
                """, (rs, n) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", rs.getObject(1, UUID.class));
            row.put("remark", rs.getString(2));
            if (!family) row.put("sharedWithFamily", rs.getBoolean(3));
            row.put("createdAt", rs.getTimestamp(4).toInstant());
            row.put("author", rs.getString(5));
            return row;
        }, tenant, enrollment, family);
    }

    // ---------------------------------------------------------------- the family's own view

    @Transactional(readOnly = true)
    public Map<String, Object> mine(UUID tenant, TenantPrincipal actor) {
        if (actor.userType() != UserType.STUDENT) throw new UnauthorizedException("Student account required.");
        List<UUID[]> own = jdbc.query("SELECT student_profile_id, institution_id FROM app.student_profile WHERE tenant_id=? AND user_account_id=? AND status='ACTIVE'",
                (rs, n) -> new UUID[] {rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)}, tenant, actor.userAccountId());
        if (own.isEmpty()) throw new ResourceNotFoundException("Active student profile not found.");
        authorizeOwn(tenant, actor, own.get(0)[1]);
        return family(tenant, own.get(0)[0], own.get(0)[1], true);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> child(UUID tenant, TenantPrincipal actor, UUID student) {
        StudentProfile child;
        try {
            child = guardians.requireActiveGuardianChild(tenant, actor, student);
        } catch (ResourceNotFoundException ex) {
            throw new ResourceNotFoundException("This child is not linked to your guardian account.");
        }
        authorizeOwn(tenant, actor, child.getInstitutionId());
        return family(tenant, child.getStudentProfileId(), child.getInstitutionId(), false);
    }

    private void authorizeOwn(UUID tenant, TenantPrincipal actor, UUID institution) {
        RbacPrincipal caller = new RbacPrincipal(tenant, actor.userAccountId());
        RbacScope own = permissions.ownScope(caller);
        if (own.institutionId() != null && !own.institutionId().equals(institution)) {
            throw new UnauthorizedException("This record is outside your active role's institution.");
        }
        permissions.authorize(caller, "RISK_VIEW_OWN", own, RbacTarget.NONE);
    }

    private Map<String, Object> family(UUID tenant, UUID student, UUID institution, boolean asStudent) {
        Map<String, Object> current = jdbc.query("""
                SELECT e.enrollment_id, sec.class_id FROM app.student_enrollment e
                  JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.section_id=e.section_id
                 WHERE e.tenant_id=? AND e.institution_id=? AND e.student_profile_id=? AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
                 ORDER BY e.started_on DESC LIMIT 1
                """, rs -> {
            if (!rs.next()) return null;
            Map<String, Object> found = new LinkedHashMap<>();
            found.put("enrollment", rs.getObject(1, UUID.class));
            found.put("class", rs.getObject(2, UUID.class));
            return found;
        }, tenant, institution, student);
        Map<String, Object> answer = new LinkedHashMap<>();
        if (current == null) {
            answer.put("ready", false);
            answer.put("reasons", List.of());
            answer.put("remarks", List.of());
            return answer;
        }
        if (asStudent && current.get("class") != null) throw new UnauthorizedException("This page is for college students. Your parents can see it.");
        UUID enrollment = (UUID) current.get("enrollment");
        RiskThresholds.Limits limits = thresholds.read(tenant, institution);
        MapSqlParameterSource p = new MapSqlParameterSource("tenant", tenant).addValue("enrollment", enrollment);
        List<Map<String, Object>> rows = named.query(ROW + FROM + " WHERE f.tenant_id=:tenant AND e.enrollment_id=:enrollment", p, row(limits.missedAssignments()));
        Map<String, Object> flag = rows.isEmpty() ? Map.of() : rows.get(0);
        answer.put("ready", !rows.isEmpty());
        answer.put("attendancePercent", flag.get("attendancePercent"));
        answer.put("level", flag.get("level"));
        answer.put("reasons", flag.getOrDefault("reasons", List.of()));
        answer.put("absentDaysInRow", flag.get("absentDaysInRow"));
        answer.put("lowMarkSubjects", flag.get("lowMarkSubjects"));
        answer.put("missedAssignments", flag.get("missedAssignments"));
        answer.put("expectedPercent", limits.warningPercent());
        answer.put("remarks", remarks(tenant, enrollment, true));
        return answer;
    }

    // ---------------------------------------------------------------- shared SQL

    private static final String ROW = """
            SELECT e.enrollment_id, sp.student_profile_id, sp.full_name, sp.student_code, e.roll_number,
                   concat_ws(' - ', COALESCE(sc.class_name, sem.label), sec.section_name) AS class_name, pr.department_id,
                   f.attendance_percent, f.attendance_level, f.academic_risk, f.continuous_absence, f.absent_days_in_row, f.low_marks,
                   f.low_mark_subjects, f.missed_assignments_30d, f.level_changed_at,
                   (SELECT count(*) FROM app.risk_remark rr WHERE rr.tenant_id=f.tenant_id AND rr.enrollment_id=f.enrollment_id) AS remark_count
            """;
    private static final String FROM = """
              FROM app.risk_flag f
              JOIN app.student_enrollment e ON e.tenant_id=f.tenant_id AND e.enrollment_id=f.enrollment_id
              JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.student_profile_id=e.student_profile_id
              JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.section_id=e.section_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
              LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.semester_id=sec.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
            """;

    private static RowMapper<Map<String, Object>> row(int missedLimit) {
        return (rs, n) -> {
            List<String> reasons = new ArrayList<>();
            if (!"NORMAL".equals(rs.getString("attendance_level"))) reasons.add("LOW_ATTENDANCE");
            if (rs.getBoolean("continuous_absence")) reasons.add("ABSENT_IN_A_ROW");
            if (rs.getBoolean("low_marks")) reasons.add("LOW_MARKS");
            if (rs.getInt("missed_assignments_30d") >= missedLimit) reasons.add("MISSED_ASSIGNMENTS");
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("enrollmentId", rs.getObject("enrollment_id", UUID.class));
            row.put("studentProfileId", rs.getObject("student_profile_id", UUID.class));
            row.put("studentName", rs.getString("full_name"));
            row.put("studentCode", rs.getString("student_code"));
            row.put("rollNumber", rs.getString("roll_number"));
            row.put("className", rs.getString("class_name"));
            row.put("departmentId", rs.getObject("department_id", UUID.class));
            row.put("attendancePercent", rs.getBigDecimal("attendance_percent"));
            row.put("level", rs.getString("attendance_level"));
            row.put("academicRisk", rs.getBoolean("academic_risk"));
            row.put("reasons", reasons);
            row.put("absentDaysInRow", rs.getInt("absent_days_in_row"));
            row.put("lowMarkSubjects", rs.getString("low_mark_subjects"));
            row.put("missedAssignments", rs.getInt("missed_assignments_30d"));
            row.put("levelChangedAt", rs.getTimestamp("level_changed_at") == null ? null : rs.getTimestamp("level_changed_at").toInstant());
            row.put("remarkCount", rs.getInt("remark_count"));
            return row;
        };
    }

    private void requireInstitution(UUID tenant, UUID institution) {
        Boolean known = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM app.institution WHERE tenant_id=? AND institution_id=?)", Boolean.class, tenant, institution);
        if (!Boolean.TRUE.equals(known)) throw new ResourceNotFoundException("Institution not found.");
    }
}
