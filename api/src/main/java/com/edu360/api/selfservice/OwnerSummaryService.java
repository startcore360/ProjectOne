package com.edu360.api.selfservice;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

/**
 * WHAT: the extra numbers an owner wants on the first screen: how many students and staff there
 * are, how much fee money has come in or is waiting, and which setup steps are still open.
 * WHY: a school owner should see the state of the school and the next thing to do without
 * opening ten pages.
 * HOW: plain count queries on the tenant's own rows (RLS also applies). Money is shown only to a
 * caller who may see the ledger (LEDGER_VIEW); the setup guide only to a caller who may manage the
 * academic structure. Every query is isolated: if one fails, that number is left out and the rest
 * of the dashboard still loads. No wrapping transaction on purpose: in PostgreSQL one failed query
 * would otherwise poison every query after it.
 */
@Service
public class OwnerSummaryService {

    private static final Logger log = LoggerFactory.getLogger(OwnerSummaryService.class);

    public record Money(BigDecimal collectedThisMonth, BigDecimal collectedTotal,
            BigDecimal pending, BigDecimal overdue) {}

    public record SetupStep(String key, String label, boolean done, String path, String hint) {}

    public record Extras(Long totalStudents, Long totalStaff, Money money, List<SetupStep> setup) {}

    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;

    public OwnerSummaryService(NamedParameterJdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    public Extras compute(UUID tenantId, TenantPrincipal caller, long activeSections) {
        Map<String, Object> p = Map.of("tenantId", tenantId);
        Long students = safe("students", () -> count(
                "SELECT count(*) FROM app.student_profile WHERE tenant_id=:tenantId AND status='ACTIVE'", p));
        Long staff = safe("staff", () -> count(
                "SELECT count(*) FROM app.staff_profile WHERE tenant_id=:tenantId AND employment_status='ACTIVE'", p));

        RbacPrincipal rbac = new RbacPrincipal(tenantId, caller.userAccountId());
        Money money = null;
        if (allowed(rbac, "LEDGER_VIEW")) {
            money = safe("money", () -> money(p));
        }
        List<SetupStep> setup = null;
        if (allowed(rbac, "STRUCTURE_MANAGE")) {
            setup = setup(p, students, staff, activeSections);
        }
        return new Extras(students, staff, money, setup);
    }

    private boolean allowed(RbacPrincipal principal, String action) {
        try {
            return permissions.can(principal, action, RbacScope.tenant(), RbacTarget.NONE).allowed();
        } catch (RuntimeException ex) {
            log.warn("Dashboard permission check for {} failed: {}", action, ex.getMessage());
            return false;
        }
    }

    private Money money(Map<String, Object> p) {
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT COALESCE(SUM(paid_amount), 0) AS collected,
                       COALESCE(SUM(outstanding_amount) FILTER (WHERE status = 'ISSUED'), 0) AS pending,
                       COALESCE(SUM(outstanding_amount) FILTER (WHERE status = 'OVERDUE'), 0) AS overdue
                  FROM app.v_fee_invoice WHERE tenant_id=:tenantId
                """, p);
        BigDecimal thisMonth = jdbc.queryForObject("""
                SELECT COALESCE(SUM(amount), 0) FROM app.payment
                 WHERE tenant_id=:tenantId AND status='PAID'
                   AND paid_at >= date_trunc('month', now())
                """, p, BigDecimal.class);
        return new Money(thisMonth, (BigDecimal) row.get("collected"),
                (BigDecimal) row.get("pending"), (BigDecimal) row.get("overdue"));
    }

    private List<SetupStep> setup(Map<String, Object> p, Long students, Long staff, long activeSections) {
        List<SetupStep> steps = new ArrayList<>();
        boolean year = flag("year", "SELECT count(*) FROM app.academic_session WHERE tenant_id=:tenantId AND status='ACTIVE'", p);
        boolean subjects = flag("subjects", "SELECT count(*) FROM app.subject WHERE tenant_id=:tenantId", p);
        boolean timetable = flag("timetable", "SELECT count(*) FROM app.timetable_slot WHERE tenant_id=:tenantId", p);
        boolean fees = flag("fees", "SELECT count(*) FROM app.fee_structure WHERE tenant_id=:tenantId AND status IN ('LIVE','PENDING_APPROVAL')", p);
        boolean notice = flag("notice", "SELECT count(*) FROM app.notice WHERE tenant_id=:tenantId", p);

        steps.add(new SetupStep("year", "Academic year", year, "/university/setup/calendar-events",
                "Create the current year so classes and students have a place."));
        steps.add(new SetupStep("classes", "Classes and sections", activeSections > 0, "/university/setup/structure?tab=classes",
                "Add each class and its sections (for example 8-A, 8-B)."));
        steps.add(new SetupStep("subjects", "Subjects", subjects, "/university/setup/structure?tab=subjects",
                "List the subjects you teach, then give them to classes."));
        steps.add(new SetupStep("staff", "Teachers and staff", staff != null && staff > 0, "/university/staff",
                "Add your teachers and office staff. A file upload is quickest."));
        steps.add(new SetupStep("students", "Students and guardians", students != null && students > 0, "/tenants/students",
                "Upload one file with students and their guardians."));
        steps.add(new SetupStep("timetable", "Timetable", timetable, "/academic/timetable",
                "Plan which teacher teaches which class in each period."));
        steps.add(new SetupStep("fees", "Fees", fees, "/finance/structures",
                "Set the fee structure. You can hand fees to your accountant later and still step in."));
        steps.add(new SetupStep("notice", "First notice", notice, "/notices",
                "Tell parents and staff that the school is ready."));
        return steps;
    }

    private boolean flag(String name, String sql, Map<String, Object> p) {
        Long n = safe(name, () -> count(sql, p));
        return n != null && n > 0;
    }

    private Long count(String sql, Map<String, Object> p) {
        Long n = jdbc.queryForObject(sql, p, Long.class);
        return n == null ? 0L : n;
    }

    private <T> T safe(String name, Supplier<T> query) {
        try {
            return query.get();
        } catch (RuntimeException ex) {
            log.warn("Dashboard figure '{}' could not be read: {}", name, ex.getMessage());
            return null;
        }
    }
}
