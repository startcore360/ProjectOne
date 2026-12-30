package com.edu360.api.risk;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.edu360.api.selfservice.InAppNotifier;

/**
 * WHAT: tells people that a student's attendance level changed: the parents, the college student, the class teacher and
 * mentor, and the HOD (D1 alert table, UD-56). Never on the first calculation; RiskCalculator does not record that one.
 *
 * HOW: a level change waits on the flag (level_changed_at newer than level_alerted_at) until everyone has the message.
 * The dedupe key holds the moment of the change, so a repeat run never sends twice for the same change.
 *
 * PREFERENCES: a parent whose link has "may be contacted" switched off gets nothing. A school student is never told.
 */
@Component
public class RiskAlerts {
    private static final Logger log = LoggerFactory.getLogger(RiskAlerts.class);
    static final String TRIGGER = "RISK_LEVEL_CHANGED", ENTITY = "RISK_FLAG";
    private static final int BATCH = 200;

    private final JdbcTemplate jdbc;
    private final InAppNotifier notifier;

    public RiskAlerts(@Qualifier("jdbcTemplate") JdbcTemplate jdbc, InAppNotifier notifier) {
        this.jdbc = jdbc;
        this.notifier = notifier;
    }

    private record Change(UUID flag, UUID institution, String level, BigDecimal percent, Timestamp at, String student, String className) {}
    private record Recipient(UUID user, String kind) {}

    /** Sends every waiting change of one tenant. Returns how many changes were finished. */
    int send(UUID tenant, UUID actor) {
        int finished = 0;
        List<Change> waiting;
        UUID after = null;
        // Goes through each waiting change once per run, also when some of them fail.
        while (!(waiting = waiting(tenant, after)).isEmpty()) {
            Map<UUID, List<Recipient>> people = recipients(tenant, waiting.stream().map(Change::flag).toArray(UUID[]::new));
            for (Change change : waiting) {
                try {
                    if (tell(tenant, actor, change, people.getOrDefault(change.flag(), List.of()))) finished++;
                } catch (RuntimeException ex) {
                    log.warn("event=risk_alert status=failed tenant={} flag={}", tenant, change.flag(), ex);
                }
            }
            after = waiting.get(waiting.size() - 1).flag();
        }
        return finished;
    }

    private boolean tell(UUID tenant, UUID actor, Change change, List<Recipient> people) {
        List<String> keys = new ArrayList<>();
        for (Recipient person : people) {
            String key = "risk-" + change.flag() + "-" + change.at().getTime() + "-" + person.user();
            keys.add(key);
            notifier.notify(tenant, person.user(), change.institution(), TRIGGER, title(person.kind(), change), body(person.kind(), change),
                    ENTITY, change.flag(), actor, "NORMAL", key);
        }
        // The notifier keeps its own failures quiet, so count what really arrived; anything missing is tried again next minute.
        Integer stored = keys.isEmpty() ? Integer.valueOf(0) : jdbc.queryForObject(
                "SELECT count(DISTINCT dedupe_key) FROM app.notification WHERE tenant_id=? AND dedupe_key = ANY (?)",
                Integer.class, tenant, keys.toArray(new String[0]));
        if (stored == null || stored < keys.size()) return false;
        jdbc.update("UPDATE app.risk_flag SET level_alerted_at=level_changed_at, updated_by=? WHERE tenant_id=? AND risk_flag_id=? AND level_changed_at=?",
                actor, tenant, change.flag(), change.at());
        return true;
    }

    private static String title(String kind, Change c) {
        return switch (kind) {
            case "STUDENT" -> "Your attendance level changed";
            case "GUARDIAN" -> c.student() + ": attendance level changed";
            default -> c.student() + " (" + c.className() + "): attendance level changed";
        };
    }

    private static String body(String kind, Change c) {
        String percent = c.percent().stripTrailingZeros().toPlainString() + "%";
        if ("STAFF".equals(kind)) {
            return "Attendance is now " + percent + ". Level: " + staffLabel(c.level()) + ". Open Students at risk to see the reasons.";
        }
        String who = "STUDENT".equals(kind) ? "Your attendance" : "Attendance";
        return who + " is now " + percent + ". Level: " + familyLabel(c.level()) + "."
                + ("NORMAL".equals(c.level()) ? " Well done, keep it up." : " Open Progress and support to see the reasons.");
    }

    static String familyLabel(String level) {
        return switch (level) { case "CRITICAL" -> "Needs support"; case "WARNING" -> "Needs attention"; default -> "On track"; };
    }

    static String staffLabel(String level) {
        return switch (level) { case "CRITICAL" -> "Critical"; case "WARNING" -> "Warning"; default -> "On track"; };
    }

    /** Changes older than two days are no longer news (for example when the risk module was switched off in between). */
    private List<Change> waiting(UUID tenant, UUID after) {
        return jdbc.query("""
                SELECT f.risk_flag_id, f.institution_id, f.attendance_level, f.attendance_percent, f.level_changed_at, sp.full_name,
                       concat_ws(' - ', COALESCE(sc.class_name, sem.label), sec.section_name)
                  FROM app.risk_flag f
                  JOIN app.student_enrollment e ON e.tenant_id=f.tenant_id AND e.enrollment_id=f.enrollment_id
                  JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.student_profile_id=e.student_profile_id
                  JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.section_id=e.section_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.semester_id=sec.semester_id
                 WHERE f.tenant_id=? AND f.level_changed_at IS NOT NULL AND f.level_alerted_at IS DISTINCT FROM f.level_changed_at
                   AND f.level_changed_at>now()-interval '2 days' AND f.attendance_percent IS NOT NULL
                   AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL AND sp.status='ACTIVE'
                   AND (?::uuid IS NULL OR f.risk_flag_id>?::uuid)
                 ORDER BY f.risk_flag_id LIMIT ?
                """, (rs, n) -> new Change(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(4),
                rs.getTimestamp(5), rs.getString(6), rs.getString(7)), tenant, after, after, BATCH);
    }

    /** One line per person and flag: someone who is both mentor and class teacher gets one message. */
    private Map<UUID, List<Recipient>> recipients(UUID tenant, UUID[] flags) {
        Map<UUID, List<Recipient>> people = new HashMap<>();
        jdbc.query("""
                WITH waiting AS (
                  SELECT f.risk_flag_id, e.institution_id, e.student_profile_id, e.section_id, sec.class_id, sec.class_teacher_user_id, pr.department_id
                    FROM app.risk_flag f
                    JOIN app.student_enrollment e ON e.tenant_id=f.tenant_id AND e.enrollment_id=f.enrollment_id
                    JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.section_id=e.section_id
                    LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.semester_id=sec.semester_id
                    LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
                    LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
                   WHERE f.tenant_id=? AND f.risk_flag_id = ANY (?)
                ), staff_of_section AS (
                  SELECT section_id, staff_assignment_id, effective_from, effective_to FROM app.class_teacher_assignment WHERE tenant_id=?
                  UNION ALL
                  SELECT section_id, staff_assignment_id, effective_from, effective_to FROM app.mentor_assignment WHERE tenant_id=?
                ), people AS (
                  SELECT w.risk_flag_id, gp.user_account_id AS user_id, 'GUARDIAN' AS kind, 1 AS rank
                    FROM waiting w
                    JOIN app.student_guardian_link gl ON gl.tenant_id=? AND gl.student_profile_id=w.student_profile_id
                         AND gl.status='ACTIVE' AND gl.contact_authorized
                    JOIN app.guardian_profile gp ON gp.tenant_id=gl.tenant_id AND gp.guardian_profile_id=gl.guardian_profile_id
                  UNION ALL
                  SELECT w.risk_flag_id, sp.user_account_id, 'STUDENT', 2
                    FROM waiting w JOIN app.student_profile sp ON sp.tenant_id=? AND sp.student_profile_id=w.student_profile_id
                   WHERE w.class_id IS NULL
                  UNION ALL
                  SELECT w.risk_flag_id, w.class_teacher_user_id, 'STAFF', 3 FROM waiting w
                  UNION ALL
                  SELECT w.risk_flag_id, sp.user_account_id, 'STAFF', 3
                    FROM waiting w JOIN staff_of_section s ON s.section_id=w.section_id AND s.effective_from<=CURRENT_DATE
                         AND (s.effective_to IS NULL OR s.effective_to>=CURRENT_DATE)
                    JOIN app.staff_assignment sa ON sa.tenant_id=? AND sa.staff_assignment_id=s.staff_assignment_id AND sa.status='ACTIVE'
                    JOIN app.staff_profile sp ON sp.tenant_id=sa.tenant_id AND sp.staff_profile_id=sa.staff_profile_id
                  UNION ALL
                  SELECT w.risk_flag_id, ura.user_account_id, 'STAFF', 3
                    FROM waiting w
                    JOIN app.user_role_assignment ura ON ura.tenant_id=? AND ura.institution_id=w.institution_id AND ura.department_id=w.department_id
                         AND ura.status='ACTIVE' AND ura.effective_from<=now() AND (ura.effective_to IS NULL OR ura.effective_to>now())
                    JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
                         AND rd.role_code='HEAD_OF_DEPARTMENT'
                )
                SELECT DISTINCT ON (p.risk_flag_id, p.user_id) p.risk_flag_id, p.user_id, p.kind
                  FROM people p JOIN app.user_account u ON u.tenant_id=? AND u.user_account_id=p.user_id AND u.status='ACTIVE'
                 ORDER BY p.risk_flag_id, p.user_id, p.rank
                """, rs -> {
            people.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new Recipient(rs.getObject(2, UUID.class), rs.getString(3)));
        }, tenant, flags, tenant, tenant, tenant, tenant, tenant, tenant, tenant);
        return people;
    }
}
