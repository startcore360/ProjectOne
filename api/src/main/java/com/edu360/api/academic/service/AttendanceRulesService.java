package com.edu360.api.academic.service;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * WHAT: the attendance rules of one institution (ATTENDANCE_RULES_SET): the minimum attendance for the institution and
 * for a department, each with a start date, and how a school takes its register.
 *
 * <p>The minimum lives only in app.attendance_threshold_policy, which the hall ticket check reads (PO-T02). A row counts
 * from effective_from until effective_to; a later row may already be saved next to today's (NB-22). Dates come from the
 * database, because the hall ticket check compares with the database's own date.
 */
@Service
public class AttendanceRulesService {
    static final String ACTION = "ATTENDANCE_RULES_SET";
    static final String PATTERN_KEY = "attendance.school_marking_pattern";
    static final String TEACHER_CHOICE = "TEACHER_CHOICE";
    private static final List<String> PATTERNS = List.of(TEACHER_CHOICE, "FULL_DAY", "TWICE_DAILY");
    private static final String ROW = """
            SELECT attendance_threshold_policy_id,institution_id,department_id,minimum_attendance_percentage,
                   effective_from,effective_to,is_active FROM app.attendance_threshold_policy
            """;

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private AuditLogService audit;

    public AttendanceRulesService(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    @Autowired(required = false)
    public void setAudit(AuditLogService audit) { this.audit = audit; }

    @Transactional(readOnly = true)
    public Map<String, Object> rules(UUID tenant, TenantPrincipal actor, UUID institution) {
        authorize(tenant, actor, institution, null);
        String type = institutionType(tenant, institution);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("institutionId", institution);
        view.put("institutionType", type);
        view.put("today", today());
        view.put("minimums", jdbc.query("""
                SELECT p.attendance_threshold_policy_id,p.department_id,d.department_name,p.minimum_attendance_percentage,
                       p.effective_from,p.effective_to,p.effective_from>CURRENT_DATE AS planned
                  FROM app.attendance_threshold_policy p
                  LEFT JOIN app.department d ON d.tenant_id=p.tenant_id AND d.department_id=p.department_id
                 WHERE p.tenant_id=? AND p.institution_id=? AND p.is_active
                   AND (p.effective_to IS NULL OR p.effective_to>=CURRENT_DATE)
                 ORDER BY p.department_id IS NOT NULL,d.department_name,p.effective_from
                """, (rs, i) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", rs.getObject(1, UUID.class));
            row.put("departmentId", rs.getObject(2, UUID.class));
            row.put("departmentName", rs.getString(3));
            row.put("minimumPercent", rs.getBigDecimal(4));
            row.put("from", rs.getObject(5, LocalDate.class));
            row.put("to", rs.getObject(6, LocalDate.class));
            row.put("planned", rs.getBoolean(7));
            return row;
        }, tenant, institution));
        view.put("departments", jdbc.query("""
                SELECT department_id,department_name FROM app.department
                 WHERE tenant_id=? AND institution_id=? AND status='ACTIVE' ORDER BY department_name
                """, (rs, i) -> Map.of("id", rs.getObject(1, UUID.class), "name", rs.getString(2)), tenant, institution));
        view.put("markingPattern", "SCHOOL".equals(type) ? markingPattern(jdbc, tenant, institution) : null);
        return view;
    }

    /** Saves a minimum from a day on. What counts until that day keeps counting; a minimum planned for later stays too. */
    @Transactional
    public Map<String, Object> setMinimum(UUID tenant, TenantPrincipal actor, UUID institution, UUID department,
            BigDecimal value, LocalDate effectiveFrom) {
        authorize(tenant, actor, institution, department);
        institutionType(tenant, institution);
        if (value == null || value.signum() < 0 || value.compareTo(new BigDecimal("100")) > 0 || value.stripTrailingZeros().scale() > 2) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED",
                    "Enter a minimum from 0 to 100, with at most two decimals.", "minimumAttendancePercentage");
        }
        LocalDate today = today();
        LocalDate from = effectiveFrom == null ? today : effectiveFrom;
        if (from.isBefore(today)) {
            throw new BusinessRuleViolationException("ATTENDANCE_RULE_DATE_PAST",
                    "The start date is in the past. Choose today or a later date.", "effectiveFrom");
        }
        if (department != null) {
            Boolean known = jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM app.department WHERE tenant_id=? AND institution_id=? AND department_id=? AND status='ACTIVE')",
                    Boolean.class, tenant, institution, department);
            if (!Boolean.TRUE.equals(known)) throw new ResourceNotFoundException("Department not found.");
        }
        lock(tenant, institution);
        Date start = Date.valueOf(from);
        LocalDate next = jdbc.query("""
                SELECT min(effective_from) FROM app.attendance_threshold_policy
                 WHERE tenant_id=? AND institution_id=? AND department_id IS NOT DISTINCT FROM ? AND is_active AND effective_from>?
                """, rs -> rs.next() ? rs.getObject(1, LocalDate.class) : null, tenant, institution, department, start);
        jdbc.update("""
                UPDATE app.attendance_threshold_policy SET is_active=false,updated_by=?,updated_at=now()
                 WHERE tenant_id=? AND institution_id=? AND department_id IS NOT DISTINCT FROM ? AND is_active AND effective_from=?
                """, actor.userAccountId(), tenant, institution, department, start);
        jdbc.update("""
                UPDATE app.attendance_threshold_policy SET effective_to=?,updated_by=?,updated_at=now()
                 WHERE tenant_id=? AND institution_id=? AND department_id IS NOT DISTINCT FROM ? AND is_active
                   AND effective_from<? AND (effective_to IS NULL OR effective_to>=?)
                """, Date.valueOf(from.minusDays(1)), actor.userAccountId(), tenant, institution, department, start, start);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.attendance_threshold_policy(tenant_id,attendance_threshold_policy_id,institution_id,department_id,
                 minimum_attendance_percentage,effective_from,effective_to,is_active,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,true,?,?)
                """, tenant, id, institution, department, value, start, next == null ? null : Date.valueOf(next.minusDays(1)),
                actor.userAccountId(), actor.userAccountId());
        record(institution, "ATTENDANCE_MINIMUM", id, null, Map.of("minimumPercent", value.toPlainString(),
                "from", from.toString(), "department", department == null ? "ALL" : department.toString()));
        return jdbc.queryForMap(ROW + " WHERE tenant_id=? AND attendance_threshold_policy_id=?", tenant, id);
    }

    /**
     * Takes back a minimum that has not started, or ends a department's own minimum so the institution's counts again.
     * The institution's minimum in force can only be replaced: without one no hall ticket could be checked.
     */
    @Transactional
    public void removeMinimum(UUID tenant, TenantPrincipal actor, UUID institution, UUID id) {
        authorize(tenant, actor, institution, null);
        lock(tenant, institution);
        List<Map<String, Object>> found = jdbc.queryForList(ROW + """
                 WHERE tenant_id=? AND institution_id=? AND attendance_threshold_policy_id=? AND is_active
                   AND (effective_to IS NULL OR effective_to>=CURRENT_DATE)
                """, tenant, institution, id);
        if (found.isEmpty()) throw new ResourceNotFoundException("This minimum attendance was already changed. Refresh the page.");
        Map<String, Object> row = found.get(0);
        UUID department = (UUID) row.get("department_id");
        LocalDate today = today();
        LocalDate from = ((Date) row.get("effective_from")).toLocalDate();
        if (from.isAfter(today)) {
            jdbc.update("""
                    UPDATE app.attendance_threshold_policy SET is_active=false,updated_by=?,updated_at=now()
                     WHERE tenant_id=? AND attendance_threshold_policy_id=?
                    """, actor.userAccountId(), tenant, id);
            jdbc.update("""
                    UPDATE app.attendance_threshold_policy SET effective_to=?,updated_by=?,updated_at=now()
                     WHERE tenant_id=? AND institution_id=? AND department_id IS NOT DISTINCT FROM ? AND is_active AND effective_to=?
                    """, row.get("effective_to"), actor.userAccountId(), tenant, institution, department, Date.valueOf(from.minusDays(1)));
        } else if (department == null) {
            throw new BusinessRuleViolationException("ATTENDANCE_RULE_REQUIRED",
                    "The institution must always have a minimum attendance. Set a new one instead of removing it.");
        } else {
            boolean startedToday = from.equals(today);
            jdbc.update("""
                    UPDATE app.attendance_threshold_policy SET is_active=?,effective_to=?,updated_by=?,updated_at=now()
                     WHERE tenant_id=? AND attendance_threshold_policy_id=?
                    """, !startedToday, startedToday ? row.get("effective_to") : Date.valueOf(today.minusDays(1)),
                    actor.userAccountId(), tenant, id);
        }
        record(institution, "ATTENDANCE_MINIMUM", id, Map.of("minimumPercent", String.valueOf(row.get("minimum_attendance_percentage")),
                "from", from.toString()), Map.of("removed", "true"));
    }

    /** How the teachers of this school take the register; everyone who may see attendance there may read it. */
    @Transactional(readOnly = true)
    public Map<String, Object> pattern(UUID tenant, TenantPrincipal actor, UUID institution) {
        RbacPrincipal caller = new RbacPrincipal(tenant, actor.userAccountId());
        RbacScope own = permissions.ownScope(caller);
        RbacScope scope = Objects.equals(own.institutionId(), institution) ? own : permissions.targetScope(caller, institution, null);
        permissions.authorize(caller, "ATTENDANCE_VIEW", scope, RbacTarget.NONE);
        return Map.of("markingPattern", markingPattern(jdbc, tenant, institution));
    }

    @Transactional
    public Map<String, Object> setPattern(UUID tenant, TenantPrincipal actor, UUID institution, String pattern) {
        authorize(tenant, actor, institution, null);
        if (!"SCHOOL".equals(institutionType(tenant, institution))) {
            throw new BusinessRuleViolationException("ATTENDANCE_PATTERN_SCHOOL_ONLY", "Only a school chooses how the daily register is taken.");
        }
        if (!PATTERNS.contains(pattern)) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose one of the listed ways to take the register.", "markingPattern");
        }
        lock(tenant, institution);
        String before = markingPattern(jdbc, tenant, institution);
        if (before.equals(pattern)) return Map.of("markingPattern", pattern);
        Integer version = jdbc.queryForObject("""
                SELECT COALESCE(max(version_no),0)+1 FROM app.setting_value
                 WHERE tenant_id=? AND setting_key=? AND scope_level='INSTITUTION' AND institution_id=?
                """, Integer.class, tenant, PATTERN_KEY, institution);
        jdbc.update("""
                UPDATE app.setting_value SET status='SUPERSEDED',updated_at=now(),updated_by=?,row_version=row_version+1
                 WHERE tenant_id=? AND setting_key=? AND scope_level='INSTITUTION' AND institution_id=? AND status='ACTIVE'
                """, actor.userAccountId(), tenant, PATTERN_KEY, institution);
        jdbc.update("""
                INSERT INTO app.setting_value(tenant_id,setting_value_id,setting_key,scope_level,institution_id,value,version_no,
                 status,effective_from,change_reason,created_by,updated_by)
                VALUES (?,?,?,'INSTITUTION',?,to_jsonb(?::text),?,'ACTIVE',now(),'Attendance rules screen',?,?)
                """, tenant, UUID.randomUUID(), PATTERN_KEY, institution, pattern, version, actor.userAccountId(), actor.userAccountId());
        record(institution, "ATTENDANCE_MARKING_PATTERN", institution, Map.of("markingPattern", before), Map.of("markingPattern", pattern));
        return Map.of("markingPattern", pattern);
    }

    /** The saved choice, else what the register screen always offered: the teacher chooses. */
    static String markingPattern(JdbcTemplate jdbc, UUID tenant, UUID institution) {
        String saved = jdbc.query("""
                SELECT value #>> '{}' FROM app.setting_value
                 WHERE tenant_id=? AND setting_key=? AND scope_level='INSTITUTION' AND institution_id=? AND status='ACTIVE'
                   AND effective_from<=now() ORDER BY version_no DESC LIMIT 1
                """, rs -> rs.next() ? rs.getString(1) : null, tenant, PATTERN_KEY, institution);
        return saved != null && PATTERNS.contains(saved) ? saved : TEACHER_CHOICE;
    }

    private String institutionType(UUID tenant, UUID institution) {
        String type = jdbc.query("SELECT institution_type FROM app.institution WHERE tenant_id=? AND institution_id=?",
                rs -> rs.next() ? rs.getString(1) : null, tenant, institution);
        if (type == null) throw new ResourceNotFoundException("Institution not found.");
        return type;
    }

    private LocalDate today() { return jdbc.queryForObject("SELECT CURRENT_DATE", LocalDate.class); }

    private void lock(UUID tenant, UUID institution) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "attendance-rules:" + tenant + ":" + institution);
    }

    private void authorize(UUID tenant, TenantPrincipal actor, UUID institution, UUID department) {
        RbacPrincipal caller = new RbacPrincipal(tenant, actor.userAccountId());
        permissions.authorize(caller, ACTION, permissions.targetScope(caller, institution, department), RbacTarget.NONE);
    }

    private void record(UUID institution, String entity, UUID id, Map<String, Object> before, Map<String, Object> after) {
        if (audit != null) audit.record(new AuditEntry(AuditEventType.ATTENDANCE_RULES_CHANGED, ACTION, entity, id, institution,
                before, after, 1, "N", "SUCCESS"));
    }
}
