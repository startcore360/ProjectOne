package com.edu360.api.selfservice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.attendance.PrincipalAttendanceDashboardReadPort;
import com.edu360.api.attendance.SubstitutePlanningAttendanceReadPort;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;

/**
 * Permission-scoped dashboard read models. Every metric is isolated so one unavailable source
 * cannot fail the dashboard. All queries are tenant constrained and inherit database RLS.
 */
@Service
public class OwnerSummaryService {
    private static final Logger log = LoggerFactory.getLogger(OwnerSummaryService.class);
    private static final String RETRY_MESSAGE = "Could not load this. Try again, or contact your Admin.";

    public record Money(BigDecimal collectedThisMonth, BigDecimal collectedTotal,
            BigDecimal pending, BigDecimal overdue) {}
    public record SetupStep(String key, String label, boolean done, String path, String hint) {}
    public record MetricResult(String status, Object value, String message) {
        static MetricResult success(Object value) { return new MetricResult("SUCCESS", value, null); }
        static MetricResult error() { return new MetricResult("ERROR", null, RETRY_MESSAGE); }
        static MetricResult denied() {
            return new MetricResult("DENIED", null, "You don't have access to this information. Contact your Admin if you need access.");
        }
    }
    public record Extras(Long totalStudents, Long totalStaff, Money money,
            List<SetupStep> setup, Map<String, MetricResult> metrics) {}

    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final PrincipalAttendanceDashboardReadPort staffAttendance;
    private final SubstitutePlanningAttendanceReadPort substitutes;
    private final ApprovalInboxService approvals;
    private final RoleMetricsService roleMetrics;

    public OwnerSummaryService(NamedParameterJdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this(jdbc, permissions, null, null, null);
    }

    public OwnerSummaryService(NamedParameterJdbcTemplate jdbc, PermissionEvaluatorService permissions,
            PrincipalAttendanceDashboardReadPort staffAttendance,
            SubstitutePlanningAttendanceReadPort substitutes, ApprovalInboxService approvals) {
        this(jdbc, permissions, staffAttendance, substitutes, approvals, new RoleMetricsService(jdbc, permissions));
    }

    @Autowired
    public OwnerSummaryService(NamedParameterJdbcTemplate jdbc, PermissionEvaluatorService permissions,
            PrincipalAttendanceDashboardReadPort staffAttendance,
            SubstitutePlanningAttendanceReadPort substitutes, ApprovalInboxService approvals,
            RoleMetricsService roleMetrics) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.staffAttendance = staffAttendance;
        this.substitutes = substitutes;
        this.approvals = approvals;
        this.roleMetrics = roleMetrics;
    }

    public UUID scopedInstitutionId(UUID tenantId) { return dashboardInstitution(tenantId); }

    public Extras compute(UUID tenantId, TenantPrincipal caller, Long activeSections) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId);
        UUID institutionId = dashboardInstitution(tenantId);
        if (institutionId != null) p.addValue("institutionId", institutionId);
        RbacPrincipal rbac = new RbacPrincipal(tenantId, caller.userAccountId());
        boolean canViewStudents = allowed(rbac, "STUDENT_SEARCH", institutionId);
        boolean canViewStaff = allowed(rbac, "STAFF_RECORD_VIEW", institutionId);
        Long students = canViewStudents ? safe("students", () -> count(
                "SELECT count(*) FROM app.student_profile WHERE tenant_id=:tenantId AND status='ACTIVE'" + institutionFilter("institution_id", institutionId, p), p)) : null;
        Long staff = canViewStaff ? safe("staff", () -> staffCount(p, institutionId)) : null;
        boolean canSeeMoney = allowed(rbac, "LEDGER_VIEW", institutionId);
        Money money = canSeeMoney ? safe("money", () -> money(p)) : null;
        List<SetupStep> setup = institutionId != null && allowed(rbac, "STRUCTURE_MANAGE", institutionId)
                ? setup(p, tenantId, institutionId, students, staff) : null;

        Map<String, MetricResult> metrics = new LinkedHashMap<>();
        metrics.put("students", students == null ? (canViewStudents ? MetricResult.error() : MetricResult.denied()) : MetricResult.success(students));
        metrics.put("staff", staff == null ? (canViewStaff ? MetricResult.error() : MetricResult.denied()) : MetricResult.success(staff));
        add(metrics, "pendingAdmissions", rbac, "APPLICATION_VERIFY", institutionId,
                () -> count("SELECT count(*) FROM app.admission_application WHERE tenant_id=:tenantId AND verification_status='PENDING' AND status IN ('SUBMITTED','SCRUTINIZED')" + institutionFilter("institution_id", institutionId, p), p));
        add(metrics, "documentsPending", rbac, "APPLICATION_VERIFY", institutionId,
                () -> count("SELECT count(*) FROM app.student_document WHERE tenant_id=:tenantId AND status IN ('PENDING','SUBMITTED')" + institutionFilter("institution_id", institutionId, p), p));
        add(metrics, "staffAttendanceToday", rbac, "STAFF_ATTENDANCE_CHECKIN_REVIEW", institutionId,
                () -> staffAttendanceCounts(tenantId, institutionId));
        add(metrics, "studentAttendanceToday", rbac, "ATTENDANCE_VIEW", institutionId,
                () -> studentAttendance(p, institutionId));
        add(metrics, "pendingApprovals", rbac, "APPROVAL_DELEGATE", institutionId,
                () -> pendingApprovals(tenantId, caller));
        add(metrics, "resultsAwaitingApproval", rbac, "RESULT_PUBLISH", institutionId,
                () -> count("SELECT count(*) FROM app.report_card WHERE tenant_id=:tenantId AND status='MODERATED'" + institutionFilter("institution_id", institutionId, p), p));
        // BLK-06 (retest 22 Dec): "Results awaiting approval" counts report cards ready to publish, so it read 0
        // while a school's entered marks waited for the Principal. This counts those marks (same rule as the queue).
        add(metrics, "marksAwaitingApproval", rbac, "MARKS_APPROVE_PRINCIPAL", institutionId,
                () -> marksAwaitingApproval(p, institutionId));
        add(metrics, "staffOnLeave", rbac, "STAFF_RECORD_VIEW", institutionId,
                () -> staffAway(tenantId, institutionId, "ON_LEAVE"));
        add(metrics, "substitutesNeededToday", rbac, "STAFF_ATTENDANCE_CHECKIN_REVIEW", institutionId,
                () -> staffAway(tenantId, institutionId, null));

        if (canSeeMoney) {
            metrics.put("feesCollectedThisMonth", metric("feesCollectedThisMonth", () -> collectedThisMonth(p)));
            metrics.put("feesDueToday", metric("feesDueToday", () -> feesDueToday(p)));
            metrics.put("overdueFees", metric("overdueFees", () -> overdueFees(p)));
            metrics.put("revenueTrend", metric("revenueTrend", () -> revenueTrend(p)));
        }
        metrics.putAll(roleMetrics.compute(tenantId, caller, institutionId));
        return new Extras(students, staff, money, setup, Map.copyOf(metrics));
    }

    /** Re-runs only the requested metric; there is no cross-tenant or process cache. */
    public MetricResult computeMetric(UUID tenantId, TenantPrincipal caller, String key) {
        UUID institutionId = dashboardInstitution(tenantId);
        RbacPrincipal rbac = new RbacPrincipal(tenantId, caller.userAccountId());
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId);
        if (institutionId != null) p.addValue("institutionId", institutionId);
        return switch (key) {
            case "students" -> gated(rbac, "STUDENT_SEARCH", institutionId, () -> count("SELECT count(*) FROM app.student_profile WHERE tenant_id=:tenantId AND status='ACTIVE'" + institutionFilter("institution_id", institutionId, p), p));
            case "staff" -> gated(rbac, "STAFF_RECORD_VIEW", institutionId, () -> staffCount(p, institutionId));
            case "pendingAdmissions" -> gated(rbac, "APPLICATION_VERIFY", institutionId, () -> count("SELECT count(*) FROM app.admission_application WHERE tenant_id=:tenantId AND verification_status='PENDING' AND status IN ('SUBMITTED','SCRUTINIZED')" + institutionFilter("institution_id", institutionId, p), p));
            case "documentsPending" -> gated(rbac, "APPLICATION_VERIFY", institutionId, () -> count("SELECT count(*) FROM app.student_document WHERE tenant_id=:tenantId AND status IN ('PENDING','SUBMITTED')" + institutionFilter("institution_id", institutionId, p), p));
            case "staffAttendanceToday" -> gated(rbac, "STAFF_ATTENDANCE_CHECKIN_REVIEW", institutionId, () -> staffAttendanceCounts(tenantId, institutionId));
            case "studentAttendanceToday" -> gated(rbac, "ATTENDANCE_VIEW", institutionId, () -> studentAttendance(p, institutionId));
            case "pendingApprovals" -> gated(rbac, "APPROVAL_DELEGATE", institutionId, () -> pendingApprovals(tenantId, caller));
            case "resultsAwaitingApproval" -> gated(rbac, "RESULT_PUBLISH", institutionId, () -> count("SELECT count(*) FROM app.report_card WHERE tenant_id=:tenantId AND status='MODERATED'" + institutionFilter("institution_id", institutionId, p), p));
            case "marksAwaitingApproval" -> gated(rbac, "MARKS_APPROVE_PRINCIPAL", institutionId, () -> marksAwaitingApproval(p, institutionId));
            case "staffOnLeave" -> gated(rbac, "STAFF_RECORD_VIEW", institutionId, () -> staffAway(tenantId, institutionId, "ON_LEAVE"));
            case "substitutesNeededToday" -> gated(rbac, "STAFF_ATTENDANCE_CHECKIN_REVIEW", institutionId, () -> staffAway(tenantId, institutionId, null));
            case "feesCollectedThisMonth" -> feeGated(rbac, institutionId, () -> collectedThisMonth(p));
            case "feesDueToday" -> feeGated(rbac, institutionId, () -> feesDueToday(p));
            case "overdueFees" -> feeGated(rbac, institutionId, () -> overdueFees(p));
            case "revenueTrend" -> feeGated(rbac, institutionId, () -> revenueTrend(p));
            default -> {
                MetricResult roleMetric = roleMetrics.computeMetric(tenantId, caller, institutionId, key);
                yield roleMetric == null ? MetricResult.error() : roleMetric;
            }
        };
    }

    /**
     * School marks papers waiting for the Principal (retest 22 Dec): MARKS_SCHOOL requests whose current step is the
     * School Principal's. Papers still with a Class Teacher are not counted - the Principal cannot act on them yet.
     */
    private Long marksAwaitingApproval(MapSqlParameterSource p, UUID institutionId) {
        return count("""
                SELECT count(*) FROM app.approval_request ar
                  JOIN app.approval_step st ON st.tenant_id=ar.tenant_id AND st.approval_request_id=ar.approval_request_id
                   AND st.step_no=ar.current_step_no
                 WHERE ar.tenant_id=:tenantId AND ar.process_code IN ('MARKS_SCHOOL','MARKS_COLLEGE','MARKS_EXTERNAL') AND ar.status IN ('PENDING','IN_PROGRESS')
                   AND st.decision='PENDING' AND st.approver_role_code IN ('SCHOOL_PRINCIPAL','PRINCIPAL_COLLEGE')""" + institutionFilter("ar.institution_id", institutionId, p), p);
    }

    private void add(Map<String, MetricResult> target, String key, RbacPrincipal actor,
            String action, UUID institutionId, Supplier<Object> query) {
        target.put(key, gated(actor, action, institutionId, query));
    }

    private MetricResult gated(RbacPrincipal actor, String action, UUID institutionId, Supplier<Object> query) {
        if (!allowed(actor, action, institutionId)) return MetricResult.denied();
        return metric(action, query);
    }

    private MetricResult feeGated(RbacPrincipal actor, UUID institutionId, Supplier<Object> query) {
        if (!allowed(actor, "LEDGER_VIEW", institutionId)) return MetricResult.denied();
        return metric("fee", query);
    }

    static MetricResult metric(String name, Supplier<Object> query) {
        try {
            Object value = query.get();
            return value == null ? MetricResult.error() : MetricResult.success(value);
        } catch (RuntimeException ex) {
            log.warn("Dashboard metric '{}' could not be read: {}", name, ex.getMessage());
            return MetricResult.error();
        }
    }

    private boolean allowed(RbacPrincipal actor, String action, UUID institutionId) {
        return allowed(permissions, actor, action, institutionId);
    }

    /** Exact TENANT or INSTITUTION scope check of the active role; shared with RoleMetricsService. */
    static boolean allowed(PermissionEvaluatorService permissions, RbacPrincipal actor, String action, UUID institutionId) {
        try {
            String scope = TenantContext.currentInstitutionScope();
            if ("LIST".equals(scope)) {
                if (institutionId != null) {
                    permissions.authorize(actor, action, RbacScope.institution(institutionId), RbacTarget.NONE);
                    return true;
                }
                Set<UUID> assigned = TenantContext.currentInstitutionIds();
                if (assigned.isEmpty()) return false;
                for (UUID scopedInstitutionId : assigned) {
                    permissions.authorize(actor, action, RbacScope.institution(scopedInstitutionId), RbacTarget.NONE);
                }
                return true;
            }
            if (!"ALL".equals(scope)) return false;
            permissions.authorize(actor, action, RbacScope.tenant(), RbacTarget.NONE);
            return true;
        } catch (AccessDeniedException ex) {
            return false;
        } catch (RuntimeException ex) {
            log.warn("Dashboard permission check for {} failed: {}", action, ex.getMessage());
            return false;
        }
    }

    private UUID dashboardInstitution(UUID tenantId) {
        List<UUID> institutions = dashboardInstitutions(tenantId);
        return institutions.size() == 1 ? institutions.get(0) : null;
    }

    private List<UUID> dashboardInstitutions(UUID tenantId) {
        String scope = TenantContext.currentInstitutionScope();
        Set<UUID> assigned = TenantContext.currentInstitutionIds();
        if ("LIST".equals(scope)) return assigned.isEmpty() ? List.of() : List.copyOf(assigned);
        if (!"ALL".equals(scope)) return List.of();
        try {
            return jdbc.getJdbcOperations().query(
                    "SELECT institution_id FROM app.institution WHERE tenant_id=? AND status='ACTIVE' ORDER BY institution_id",
                    (rs, row) -> rs.getObject(1, UUID.class), tenantId);
        } catch (RuntimeException ex) {
            log.warn("Dashboard institution scope could not be read: {}", ex.getMessage());
            return List.of();
        }
    }

    static String institutionFilter(String column, UUID institutionId, MapSqlParameterSource parameters) {
        if (institutionId != null) return " AND " + column + "=:institutionId";
        if ("LIST".equals(TenantContext.currentInstitutionScope())) {
            Set<UUID> assigned = TenantContext.currentInstitutionIds();
            if (assigned.isEmpty()) return " AND 1=0";
            parameters.addValue("institutionIds", assigned);
            return " AND " + column + " IN (:institutionIds)";
        }
        return "ALL".equals(TenantContext.currentInstitutionScope()) ? "" : " AND 1=0";
    }

    private long staffCount(MapSqlParameterSource p, UUID institutionId) {
        if (institutionId != null) {
            return count("SELECT count(DISTINCT sp.staff_profile_id) FROM app.staff_profile sp JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id WHERE sp.tenant_id=:tenantId AND sa.institution_id=:institutionId AND sa.status='ACTIVE' AND sp.employment_status='ACTIVE'", p);
        }
        if ("LIST".equals(TenantContext.currentInstitutionScope())) {
            Set<UUID> assigned = TenantContext.currentInstitutionIds();
            if (assigned.isEmpty()) throw new IllegalStateException("No institution is assigned to the active role scope.");
            p.addValue("institutionIds", assigned);
            return count("SELECT count(DISTINCT sp.staff_profile_id) FROM app.staff_profile sp JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id WHERE sp.tenant_id=:tenantId AND sa.institution_id IN (:institutionIds) AND sa.status='ACTIVE' AND sp.employment_status='ACTIVE'", p);
        }
        if ("ALL".equals(TenantContext.currentInstitutionScope())) {
            return count("SELECT count(*) FROM app.staff_profile WHERE tenant_id=:tenantId AND employment_status='ACTIVE'", p);
        }
        throw new IllegalStateException("No institution is assigned to the active role scope.");
    }

    private Object staffAttendanceCounts(UUID tenantId, UUID institutionId) {
        List<UUID> institutions = dashboardInstitutions(tenantId);
        if (staffAttendance == null || institutions.isEmpty()) {
            throw new IllegalStateException("Staff attendance requires an institution in the active role scope.");
        }
        LocalDate today = jdbc.queryForObject("SELECT CURRENT_DATE", Map.of(), LocalDate.class);
        int present = 0, late = 0, absent = 0, onLeave = 0, notYetIn = 0;
        for (UUID scopedInstitutionId : institutions) {
            var counts = staffAttendance.countsFor(tenantId, scopedInstitutionId, today);
            present += counts.present();
            late += counts.late();
            absent += counts.absent();
            onLeave += counts.onLeave();
            notYetIn += counts.notYetIn();
        }
        return Map.of("present", present, "late", late, "onLeave", onLeave, "absent", absent, "notYetIn", notYetIn);
    }

    private Object staffAway(UUID tenantId, UUID institutionId, String status) {
        List<UUID> institutions = dashboardInstitutions(tenantId);
        if (substitutes == null || institutions.isEmpty()) {
            throw new IllegalStateException("Substitute attendance requires an institution in the active role scope.");
        }
        LocalDate today = jdbc.queryForObject("SELECT CURRENT_DATE", Map.of(), LocalDate.class);
        long total = 0;
        for (UUID scopedInstitutionId : institutions) {
            List<SubstitutePlanningAttendanceReadPort.StaffAway> away = substitutes.staffAwayOn(tenantId, scopedInstitutionId, today);
            total += status == null ? away.size() : away.stream().filter(item -> status.equals(item.status())).count();
        }
        return total;
    }

    private Object pendingApprovals(UUID tenantId, TenantPrincipal caller) {
        if (approvals == null) throw new IllegalStateException("Approval inbox read service is unavailable.");
        return approvals.listPendingApprovals(tenantId, caller).page().totalElements();
    }

    private Object studentAttendance(MapSqlParameterSource p, UUID institutionId) {
        LocalDate today = jdbc.queryForObject("SELECT CURRENT_DATE", Map.of(), LocalDate.class);
        p.addValue("today", today);
        Map<String, Object> row = jdbc.queryForMap("""
            SELECT count(*) FILTER (WHERE e.status='PRESENT') AS present,
                   count(*) FILTER (WHERE e.status='ABSENT') AS absent,
                   count(*) FILTER (WHERE e.status='ON_APPROVED_LEAVE') AS on_leave,
                   count(*) AS marked
              FROM app.attendance_session s
              JOIN app.attendance_entry e ON e.tenant_id=s.tenant_id
                AND e.institution_id=s.institution_id AND e.attendance_session_id=s.attendance_session_id
                AND e.academic_year=s.academic_year
             WHERE s.tenant_id=:tenantId AND s.attendance_date=:today
               AND s.held_status='HELD'
            """ + institutionFilter("s.institution_id", institutionId, p), p);
        return Map.of("present", ((Number) row.get("present")).longValue(),
                "absent", ((Number) row.get("absent")).longValue(),
                "onLeave", ((Number) row.get("on_leave")).longValue(),
                "marked", ((Number) row.get("marked")).longValue());
    }

    private Object collectedThisMonth(MapSqlParameterSource p) {
        Map<String, Object> row = jdbc.queryForMap("""
            SELECT COALESCE(SUM(collected_amount),0) AS amount
              FROM app.v_fee_collection_detail
             WHERE tenant_id=:tenantId
               AND collection_date >= date_trunc('month', CURRENT_DATE)::date
               AND collection_date < (date_trunc('month', CURRENT_DATE) + interval '1 month')::date
            """ + institutionFilter("institution_id", (UUID) p.getValue("institutionId"), p), p);
        return row.get("amount");
    }

    private Object feesDueToday(MapSqlParameterSource p) {
        Map<String, Object> row = jdbc.queryForMap("""
            SELECT count(*) AS invoices, COALESCE(SUM(outstanding_amount),0) AS amount
              FROM app.v_fee_invoice
             WHERE tenant_id=:tenantId AND due_date=CURRENT_DATE AND outstanding_amount>0
            """ + institutionFilter("institution_id", (UUID) p.getValue("institutionId"), p), p);
        return Map.of("invoices", ((Number) row.get("invoices")).longValue(), "amount", row.get("amount"));
    }

    private Object overdueFees(MapSqlParameterSource p) {
        Map<String, Object> row = jdbc.queryForMap("""
            SELECT count(*) AS invoices, COALESCE(SUM(outstanding_amount),0) AS amount
              FROM app.v_fee_invoice
             WHERE tenant_id=:tenantId AND status='OVERDUE' AND outstanding_amount>0
            """ + institutionFilter("institution_id", (UUID) p.getValue("institutionId"), p), p);
        return Map.of("invoices", ((Number) row.get("invoices")).longValue(), "amount", row.get("amount"));
    }

    private Object revenueTrend(MapSqlParameterSource p) {
        return jdbc.queryForList("""
            WITH months AS (
              SELECT generate_series(date_trunc('month',CURRENT_DATE)-interval '5 months',
                                     date_trunc('month',CURRENT_DATE), interval '1 month')::date AS month_start
            )
            SELECT to_char(m.month_start,'Mon YYYY') AS month,
                   COALESCE(SUM(c.collected_amount),0) AS amount
              FROM months m
              LEFT JOIN app.v_fee_collection_detail c
                ON c.tenant_id=:tenantId
               AND c.collection_date>=m.month_start
               AND c.collection_date<(m.month_start+interval '1 month')::date
            """ + institutionFilter("c.institution_id", (UUID) p.getValue("institutionId"), p) + """
             GROUP BY m.month_start ORDER BY m.month_start
            """, p);
    }

    private Money money(MapSqlParameterSource p) {
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT COALESCE(SUM(paid_amount), 0) AS collected,
                       COALESCE(SUM(outstanding_amount) FILTER (WHERE status = 'ISSUED'), 0) AS pending,
                       COALESCE(SUM(outstanding_amount) FILTER (WHERE status = 'OVERDUE'), 0) AS overdue
                  FROM app.v_fee_invoice WHERE tenant_id=:tenantId
                """ + institutionFilter("institution_id", (UUID) p.getValue("institutionId"), p), p);
        BigDecimal thisMonth = jdbc.queryForObject("""
                SELECT COALESCE(SUM(collected_amount), 0)
                  FROM app.v_fee_collection_detail
                 WHERE tenant_id=:tenantId
                   AND collection_date >= date_trunc('month', CURRENT_DATE)::date
                   AND collection_date < (date_trunc('month', CURRENT_DATE) + interval '1 month')::date
                """ + institutionFilter("institution_id", (UUID) p.getValue("institutionId"), p), p, BigDecimal.class);
        return new Money(thisMonth, (BigDecimal) row.get("collected"),
                (BigDecimal) row.get("pending"), (BigDecimal) row.get("overdue"));
    }

    private List<SetupStep> setup(MapSqlParameterSource p, UUID tenantId, UUID institutionId,
            Long students, Long staff) {
        List<SetupStep> steps = new ArrayList<>();
        boolean year = flag("year", "SELECT count(*) FROM app.academic_session WHERE tenant_id=:tenantId AND status='ACTIVE' AND (institution_id=:institutionId OR institution_id IS NULL)", p);
        String institutionType = institutionId == null ? "SCHOOL" : safe("institutionType", () ->
                jdbc.queryForObject("SELECT institution_type FROM app.institution WHERE tenant_id=:tenantId AND institution_id=:institutionId",
                        Map.of("tenantId", tenantId, "institutionId", institutionId), String.class));
        boolean college = "COLLEGE".equalsIgnoreCase(institutionType);
        boolean subjects = flag("subjects", "SELECT count(*) FROM app.subject WHERE tenant_id=:tenantId AND status='ACTIVE'" + institutionFilter("institution_id", institutionId, p), p);
        boolean timetable = flag("timetable", "SELECT count(*) FROM app.timetable_slot WHERE tenant_id=:tenantId AND status='PUBLISHED'" + institutionFilter("institution_id", institutionId, p), p);
        boolean fees = flag("fees", "SELECT count(*) FROM app.fee_structure WHERE tenant_id=:tenantId AND status='LIVE'" + institutionFilter("institution_id", institutionId, p), p);
        boolean notice = flag("notice", "SELECT count(*) FROM app.notice_bulletin WHERE tenant_id=:tenantId AND status='PUBLISHED'" + institutionFilter("institution_id", institutionId, p), p);
        Long uncategorised = safe("staffCategoryMissing", () -> count(
                "SELECT count(DISTINCT sp.staff_profile_id) FROM app.staff_profile sp JOIN app.staff_assignment sa ON sa.tenant_id=sp.tenant_id AND sa.staff_profile_id=sp.staff_profile_id WHERE sp.tenant_id=:tenantId AND sa.institution_id=:institutionId AND sa.status='ACTIVE' AND sp.employment_status='ACTIVE' AND sp.staff_category IS NULL", p));
        boolean category = staff != null && staff > 0 && uncategorised != null && uncategorised == 0;
        boolean approver = institutionId != null && flag("principalApprover",
                "SELECT count(*) FROM app.leave_approver_setting WHERE tenant_id=:tenantId AND institution_id=:institutionId AND subject_role='PRINCIPAL' AND status='ACTIVE' AND effective_from<=now()", p);
        boolean location = institutionId != null && flag("attendanceLocation",
                "SELECT count(*) FROM app.institution_attendance_location WHERE tenant_id=:tenantId AND institution_id=:institutionId", p);
        boolean leavePolicy = flag("leavePolicy", "SELECT count(*) FROM app.staff_leave_policy WHERE tenant_id=:tenantId AND is_active=true" + institutionFilter("institution_id", institutionId, p), p);
        String structurePath = "/university/setup/structure";
        // Schools: classes and subjects start on the school setup guide, which walks through the rest in order.
        String schoolGuidePath = "/university/setup/guide";
        String institutionList = "/university/institutions";
        String institutionDetail = institutionId == null ? institutionList : institutionList + "/" + institutionId;
        String leavePolicyPath = institutionId == null ? institutionList : institutionDetail + "/leave-policy";
        steps.add(new SetupStep("year", "Academic year", year, "/university/setup/calendar-events", "Create the current academic year."));
        if (college) {
            steps.add(new SetupStep("program", "Program", flag("program", "SELECT count(*) FROM app.program WHERE tenant_id=:tenantId AND status='ACTIVE'" + institutionFilter("institution_id", institutionId, p), p), schoolGuidePath, "Add the college's programs."));
            steps.add(new SetupStep("semester", "Semester", flag("semester", "SELECT count(*) FROM app.semester WHERE tenant_id=:tenantId" + institutionFilter("institution_id", institutionId, p), p), structurePath, "Add the semesters used by each program."));
            steps.add(new SetupStep("subjects", "Courses", subjects, schoolGuidePath, "Add the courses taught in each program and semester."));
        } else {
            steps.add(new SetupStep("classes", "Class and Section", flag("sections", "SELECT count(*) FROM app.section WHERE tenant_id=:tenantId AND status='ACTIVE'" + institutionFilter("institution_id", institutionId, p), p), schoolGuidePath, "Add classes and their sections."));
            steps.add(new SetupStep("subjects", "Subjects", subjects, schoolGuidePath, "Add the subjects taught in each class."));
        }
        steps.add(new SetupStep("staff", college ? "Faculty added" : "Staff added", staff != null && staff > 0, "/university/staff", "Add staff and complete their profiles."));
        steps.add(new SetupStep("staff_category", "Staff category set", category, "/university/staff", "Classify teaching, non-teaching and contract staff."));
        steps.add(new SetupStep("principal_approver", "Principal's leave approver assigned", approver, institutionList, "Choose who reviews the Principal's own leave: open Institutions and click Approver. If the list is empty, first create a Management or Governing Body Approver user under Users."));
        steps.add(new SetupStep("attendance_location", "Attendance location set", location,
                "/university/setup/check-in-location",
                "Set the institution's GPS attendance area and time zone."));
        steps.add(new SetupStep("leave_policy", "Leave policy set", leavePolicy, leavePolicyPath, "Configure leave entitlements for each staff category."));
        steps.add(new SetupStep("fees", "First fee structure", fees, "/finance/structures", "Create the first fee structure."));
        steps.add(new SetupStep("students", "Students added", students != null && students > 0, "/tenants/students", "Add students and their guardians."));
        steps.add(new SetupStep("timetable", "Timetable", timetable, "/academic/timetable", "Plan classes, courses and teaching periods."));
        steps.add(new SetupStep("notice", "First notice", notice, "/notices", "Publish the first institution notice."));
        return steps;
    }

    private boolean flag(String name, String sql, MapSqlParameterSource p) {
        Long n = safe(name, () -> count(sql, p));
        return n != null && n > 0;
    }

    private Long count(String sql, MapSqlParameterSource p) {
        Long n = jdbc.queryForObject(sql, p, Long.class);
        return n == null ? 0L : n;
    }

    private <T> T safe(String name, Supplier<T> query) {
        try { return query.get(); }
        catch (RuntimeException ex) {
            log.warn("Dashboard figure '{}' could not be read: {}", name, ex.getMessage());
            return null;
        }
    }
}
