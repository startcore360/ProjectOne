package com.edu360.api.risk;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.edu360.api.platformops.TenantSystemActorProvisioner;
import com.edu360.api.platformops.entitlement.ModuleEntitlementService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.TenantState;

/**
 * WHAT: keeps the risk flags up to date. Every minute it recalculates the students whose attendance, corrections, marks,
 * results, homework or assignments changed, then sends the level-change alerts. Every night it recalculates everyone,
 * which also catches what only the calendar changes (a missed assignment older than 30 days, a new holiday).
 *
 * WHY a sweep after the fact and not a call from the attendance and marks services: a failure here can then never stop or
 * undo saving attendance or marks, and a new screen that writes them cannot forget to call it. The cost is up to one
 * minute of delay.
 */
@Component
public class RiskJob {
    private static final Logger log = LoggerFactory.getLogger(RiskJob.class);
    static final String MODULE = "RISK";
    /** Rows of a transaction that was still open at the last look get their time from its start; look back far enough. */
    static final Duration OVERLAP = Duration.ofMinutes(3);
    static final Duration FIRST_LOOK = Duration.ofDays(1);

    private final TenantRepository tenants;
    private final TenantSystemActorProvisioner systemActors;
    private final ModuleEntitlementService modules;
    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final RiskCalculator calculator;
    private final RiskAlerts alerts;
    /** Per tenant: everything up to this time is done. Lost on restart, then the last day is looked at once more. */
    private final Map<UUID, Instant> doneUntil = new ConcurrentHashMap<>();

    public RiskJob(TenantRepository tenants, TenantSystemActorProvisioner systemActors, ModuleEntitlementService modules,
            @Qualifier("jdbcTemplate") JdbcTemplate jdbc, RiskCalculator calculator, RiskAlerts alerts) {
        this.tenants = tenants;
        this.systemActors = systemActors;
        this.modules = modules;
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
        this.calculator = calculator;
        this.alerts = alerts;
    }

    @Scheduled(fixedDelayString = "${app.risk.sweep.fixed-delay-ms:60000}", initialDelayString = "${app.risk.sweep.initial-delay-ms:75000}")
    public void poll() {
        forEachTenant("risk_sweep", (tenant, actor) -> {
            sweep(tenant, actor);
            alerts.send(tenant, actor);
        });
    }

    @Scheduled(cron = "${app.risk.nightly.cron:0 40 2 * * *}", zone = "Asia/Kolkata")
    public void nightly() {
        forEachTenant("risk_nightly", (tenant, actor) -> {
            long started = System.nanoTime();
            int written = 0;
            for (UUID institution : institutions(tenant)) written += Math.max(0, guarded(tenant, institution, null, actor));
            alerts.send(tenant, actor);
            log.info("event=scheduled_job_run job=risk_nightly tenant={} flags_written={} duration_ms={}", tenant, written,
                    (System.nanoTime() - started) / 1_000_000);
        });
    }

    private interface Work { void run(UUID tenant, UUID actor); }

    private void forEachTenant(String event, Work work) {
        for (Tenant tenant : tenants.findAllByOrderByTenantNameAsc()) {
            if (tenant.getState() != TenantState.ACTIVE && tenant.getState() != TenantState.TRIAL) continue;
            try {
                if (modules.disabledModules(tenant.getTenantId()).contains(MODULE)) continue;
                TenantContext.set(tenant.getTenantId(), tenant.getIsolationMode(), tenant.getDbConnectionRef(),
                        "ALL", Set.of(), "SYSTEM", ScopeType.TENANT);
                work.run(tenant.getTenantId(), systemActors.ensureActive(tenant.getTenantId()));
            } catch (RuntimeException ex) {
                log.warn("event={} status=failed tenant={}", event, tenant.getTenantId(), ex);
            } finally {
                TenantContext.clear();
            }
        }
    }

    /** Recalculates what changed since the last successful look. The caller has set the tenant context. */
    int sweep(UUID tenant, UUID actor) {
        Instant now = jdbc.queryForObject("SELECT now()", Timestamp.class).toInstant();
        Instant since = doneUntil.getOrDefault(tenant, now.minus(FIRST_LOOK));
        Map<UUID, List<UUID>> work = new LinkedHashMap<>();
        for (UUID institution : institutionsWithNewLimits(tenant, since)) work.put(institution, null);
        named.query(CHANGED, new MapSqlParameterSource("tenant", tenant).addValue("since", Timestamp.from(since)), rs -> {
            UUID institution = rs.getObject(1, UUID.class);
            if (!work.containsKey(institution)) work.put(institution, new ArrayList<>());
            List<UUID> students = work.get(institution);
            if (students != null) students.add(rs.getObject(2, UUID.class));
        });
        int written = 0;
        boolean allDone = true;
        for (Map.Entry<UUID, List<UUID>> entry : work.entrySet()) {
            int n = guarded(tenant, entry.getKey(), entry.getValue(), actor);
            if (n < 0) allDone = false; else written += n;
        }
        // After a failure the same period is looked at again next minute.
        if (allDone) doneUntil.put(tenant, now.minus(OVERLAP));
        return written;
    }

    /** -1 when it failed, so one institution never stops the others. */
    private int guarded(UUID tenant, UUID institution, List<UUID> enrollments, UUID actor) {
        try {
            return calculator.recalculate(tenant, institution, enrollments, actor);
        } catch (RuntimeException ex) {
            log.warn("event=risk_calculation status=failed tenant={} institution={}", tenant, institution, ex);
            return -1;
        }
    }

    private List<UUID> institutions(UUID tenant) {
        return jdbc.query("SELECT institution_id FROM app.institution WHERE tenant_id=? AND status NOT IN ('BLOCKED','ARCHIVED') ORDER BY institution_id",
                (rs, n) -> rs.getObject(1, UUID.class), tenant);
    }

    private List<UUID> institutionsWithNewLimits(UUID tenant, Instant since) {
        return jdbc.query("""
                SELECT i.institution_id FROM app.institution i
                 WHERE i.tenant_id=? AND i.status NOT IN ('BLOCKED','ARCHIVED')
                   AND EXISTS (SELECT 1 FROM app.setting_value v WHERE v.tenant_id=i.tenant_id AND v.setting_key = ANY (?)
                                AND v.updated_at>? AND (v.institution_id IS NULL OR v.institution_id=i.institution_id))
                 ORDER BY i.institution_id
                """, (rs, n) -> rs.getObject(1, UUID.class), tenant, RiskThresholds.KEYS.toArray(new String[0]), Timestamp.from(since));
    }

    private static final String CHANGED = """
            WITH by_enrollment AS (
              SELECT enrollment_id FROM app.attendance_entry WHERE tenant_id=:tenant AND updated_at>:since
              UNION
              SELECT a.enrollment_id FROM app.attendance_session s
                JOIN app.attendance_entry a ON a.tenant_id=s.tenant_id AND a.attendance_session_id=s.attendance_session_id AND a.academic_year=s.academic_year
               WHERE s.tenant_id=:tenant AND s.updated_at>:since
              UNION
              SELECT a.enrollment_id FROM app.attendance_correction_request r
                JOIN app.attendance_correction c ON c.tenant_id=r.tenant_id AND c.attendance_correction_request_id=r.attendance_correction_request_id
                JOIN app.attendance_entry a ON a.tenant_id=c.tenant_id AND a.attendance_entry_id=c.attendance_entry_id AND a.academic_year=c.academic_year
               WHERE r.tenant_id=:tenant AND r.updated_at>:since
              UNION
              SELECT enrollment_id FROM app.homework_status WHERE tenant_id=:tenant AND updated_at>:since
            ), by_student AS (
              SELECT student_profile_id FROM app.exam_mark WHERE tenant_id=:tenant AND updated_at>:since
              UNION SELECT student_profile_id FROM app.report_card WHERE tenant_id=:tenant AND updated_at>:since
              UNION SELECT student_profile_id FROM app.assignment_submission WHERE tenant_id=:tenant AND updated_at>:since
            ), by_section AS (
              SELECT section_id FROM app.assignment
               WHERE tenant_id=:tenant AND due_at<=now() AND due_at>now()-interval '30 days' AND (due_at>:since OR updated_at>:since)
            ), published AS (
              SELECT institution_id, section_id FROM app.result_publication WHERE tenant_id=:tenant AND updated_at>:since
            )
            SELECT e.institution_id, e.enrollment_id
              FROM app.student_enrollment e
              JOIN app.institution i ON i.tenant_id=e.tenant_id AND i.institution_id=e.institution_id AND i.status NOT IN ('BLOCKED','ARCHIVED')
             WHERE e.tenant_id=:tenant AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
               AND (e.updated_at>:since
                 OR e.enrollment_id IN (SELECT enrollment_id FROM by_enrollment)
                 OR e.student_profile_id IN (SELECT student_profile_id FROM by_student)
                 OR e.section_id IN (SELECT section_id FROM by_section)
                 OR EXISTS (SELECT 1 FROM published p WHERE p.institution_id=e.institution_id AND (p.section_id IS NULL OR p.section_id=e.section_id))
                 OR NOT EXISTS (SELECT 1 FROM app.risk_flag f WHERE f.tenant_id=e.tenant_id AND f.enrollment_id=e.enrollment_id))
             ORDER BY e.institution_id, e.enrollment_id
            """;
}
