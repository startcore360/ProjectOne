package com.edu360.api.risk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.edu360.api.exception.BusinessRuleViolationException;

/**
 * The four risk limits of one institution (D1 7.7), kept as versioned settings: the institution's own value, else the
 * tenant's, else the default of the setting (75, 65, 3, 2).
 */
@Component
public class RiskThresholds {
    static final String WARNING = "attendance.risk_warning_percent", CRITICAL = "attendance.risk_critical_percent",
            ABSENT_DAYS = "attendance.risk_absent_days", MISSED = "attendance.risk_missed_assignments";
    static final List<String> KEYS = List.of(WARNING, CRITICAL, ABSENT_DAYS, MISSED);

    /** Whole numbers only. Null means the field was left empty. */
    public record Limits(Integer warningPercent, Integer criticalPercent, Integer absentDays, Integer missedAssignments) {}

    private final JdbcTemplate jdbc;

    public RiskThresholds(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Limits read(UUID tenant, UUID institution) {
        Map<String, Integer> values = new LinkedHashMap<>();
        jdbc.query("""
                SELECT d.setting_key, round(COALESCE(
                         (SELECT (v.value #>> '{}')::numeric FROM app.setting_value v
                           WHERE v.tenant_id=? AND v.setting_key=d.setting_key AND v.scope_level='INSTITUTION'
                             AND v.institution_id=? AND v.status='ACTIVE' AND v.effective_from<=now() ORDER BY v.version_no DESC LIMIT 1),
                         (SELECT (v.value #>> '{}')::numeric FROM app.setting_value v
                           WHERE v.tenant_id=? AND v.setting_key=d.setting_key AND v.scope_level='TENANT'
                             AND v.status='ACTIVE' AND v.effective_from<=now() ORDER BY v.version_no DESC LIMIT 1),
                         (d.default_value #>> '{}')::numeric))::int
                  FROM ref.setting_definition d WHERE d.setting_key = ANY (?)
                """, rs -> { values.put(rs.getString(1), rs.getInt(2)); }, tenant, institution, tenant, KEYS.toArray(new String[0]));
        return new Limits(values.getOrDefault(WARNING, 75), values.getOrDefault(CRITICAL, 65),
                values.getOrDefault(ABSENT_DAYS, 3), values.getOrDefault(MISSED, 2));
    }

    static void check(Limits limits) {
        if (limits == null) throw invalid("Enter the risk limits.", "warningPercent");
        within(limits.warningPercent(), 1, 100, "warningPercent", "Enter a whole number from 1 to 100.");
        within(limits.criticalPercent(), 0, 99, "criticalPercent", "Enter a whole number from 0 to 99.");
        within(limits.absentDays(), 1, 30, "absentDays", "Enter a whole number from 1 to 30.");
        within(limits.missedAssignments(), 1, 30, "missedAssignments", "Enter a whole number from 1 to 30.");
        if (limits.criticalPercent() >= limits.warningPercent()) {
            throw invalid("Critical must be lower than Warning.", "criticalPercent");
        }
    }

    /** Writes a new version of each limit that changed. Returns the keys that changed; the caller holds the transaction. */
    List<String> save(UUID tenant, UUID institution, Limits next, UUID actor) {
        // Two Admins saving together wait for each other, so the version numbers never clash.
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, "risk-limits:" + tenant + ":" + institution);
        Limits now = read(tenant, institution);
        List<String> changed = new ArrayList<>();
        write(tenant, institution, WARNING, now.warningPercent(), next.warningPercent(), actor, changed);
        write(tenant, institution, CRITICAL, now.criticalPercent(), next.criticalPercent(), actor, changed);
        write(tenant, institution, ABSENT_DAYS, now.absentDays(), next.absentDays(), actor, changed);
        write(tenant, institution, MISSED, now.missedAssignments(), next.missedAssignments(), actor, changed);
        return changed;
    }

    private void write(UUID tenant, UUID institution, String key, Integer before, Integer after, UUID actor, List<String> changed) {
        if (after.equals(before)) return;
        jdbc.update("""
                UPDATE app.setting_value SET status='SUPERSEDED', updated_at=now(), updated_by=?, row_version=row_version+1
                 WHERE tenant_id=? AND setting_key=? AND scope_level='INSTITUTION' AND institution_id=? AND status='ACTIVE'
                """, actor, tenant, key, institution);
        jdbc.update("""
                INSERT INTO app.setting_value (tenant_id,setting_value_id,setting_key,scope_level,institution_id,value,version_no,
                                               status,effective_from,change_reason,created_by,updated_by)
                SELECT ?,?,?,'INSTITUTION',?,to_jsonb(?::int),
                       COALESCE((SELECT max(version_no) FROM app.setting_value WHERE tenant_id=? AND setting_key=? AND institution_id=?),0)+1,
                       'ACTIVE',now(),'Risk limits changed',?,?
                """, tenant, UUID.randomUUID(), key, institution, after, tenant, key, institution, actor, actor);
        changed.add(key);
    }

    private static void within(Integer value, int min, int max, String field, String message) {
        if (value == null || value < min || value > max) throw invalid(message, field);
    }

    private static BusinessRuleViolationException invalid(String message, String field) {
        return new BusinessRuleViolationException("VALIDATION_FAILED", message, field);
    }
}
