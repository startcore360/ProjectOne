package com.edu360.api.risk;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * WHAT: works out the risk flag of every current student of one institution (or of a few of them) in one statement and
 * writes only the flags that really changed. Running it again changes nothing.
 *
 * RULES (D1 7.7):
 * - attendance: present / (present + absent + approved leave) over submitted registers that were held. Approved leave
 *   counts as absent (UD-31). An approved correction counts, not the first mark. Nothing held yet = no level problem.
 * - absent in a row: days without any "present" since the last day present. Holidays and weekly off days are left out,
 *   so they neither add a day nor break the row. Looks back 120 days.
 * - low marks: the latest PUBLISHED paper of a subject is below its pass mark, or the student was absent for it. Marks
 *   that are not published yet are never used, because the family can see this flag.
 * - missed assignments: due in the last 30 days and not handed in (college), or marked "Not submitted" (school).
 * - academic risk is any of these.
 *
 * WHY the attendance is not read from app.v_attendance_percentage: that view is made for one student at a time and is far
 * too slow for a whole school every night. RiskFeaturesIT proves both give the same number.
 *
 * ALERTS (UD-56): the level change is recorded only when both the old and the new percentage are real numbers, so the
 * first calculation of a student never counts as a change.
 */
@Component
public class RiskCalculator {
    private static final Logger log = LoggerFactory.getLogger(RiskCalculator.class);
    static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Kolkata");
    /** Above this many students, recalculating the whole institution is quicker than sending a list. */
    static final int LIST_LIMIT = 1000;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final RiskThresholds thresholds;

    public RiskCalculator(JdbcTemplate jdbc, RiskThresholds thresholds) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
        this.thresholds = thresholds;
    }

    /** Recalculates these students, or everyone when enrollments is null. Returns how many flags were written. */
    @Transactional
    public int recalculate(UUID tenant, UUID institution, Collection<UUID> enrollments, UUID actor) {
        if (enrollments != null && enrollments.isEmpty()) return 0;
        boolean everyone = enrollments == null || enrollments.size() > LIST_LIMIT;
        // One calculation per institution at a time, also across servers: the nightly run and the minute sweep take turns.
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, "risk:" + tenant + ":" + institution);
        RiskThresholds.Limits limits = thresholds.read(tenant, institution);
        ZoneId zone = zone(tenant, institution);
        MapSqlParameterSource p = new MapSqlParameterSource("tenant", tenant).addValue("institution", institution)
                .addValue("actor", actor).addValue("today", LocalDate.now(zone)).addValue("zone", zone.getId())
                .addValue("warning", limits.warningPercent()).addValue("critical", limits.criticalPercent())
                .addValue("absentDays", limits.absentDays()).addValue("missedLimit", limits.missedAssignments());
        // Only for this transaction. Compiling the query costs more than running it for a few students, and for a whole
        // school the planner would otherwise look up every mark one by one (29 seconds instead of a few).
        jdbc.execute("SET LOCAL jit = off");
        if (everyone) jdbc.execute("SET LOCAL enable_nestloop = off");
        if (!everyone) p.addValue("enrollments", enrollments.toArray(new UUID[0]));
        return named.update(CALCULATE.replace("/*ONLY*/", everyone ? "" : "AND e.enrollment_id = ANY (:enrollments)"), p);
    }

    private ZoneId zone(UUID tenant, UUID institution) {
        String name = jdbc.query("""
                SELECT timezone FROM app.institution_attendance_location
                 WHERE tenant_id=? AND institution_id=? ORDER BY timezone LIMIT 1
                """, rs -> rs.next() ? rs.getString(1) : null, tenant, institution);
        try {
            return name == null || name.isBlank() ? DEFAULT_ZONE : ZoneId.of(name);
        } catch (java.time.DateTimeException ex) {
            log.warn("event=risk_calculation status=unknown_timezone institution={}", institution);
            return DEFAULT_ZONE;
        }
    }

    private static final String CALCULATE = """
            WITH target AS MATERIALIZED (
              SELECT e.enrollment_id, e.student_profile_id, e.section_id, e.academic_session_id, e.started_on, sec.class_id, sec.semester_id
                FROM app.student_enrollment e
                JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.institution_id=e.institution_id AND sec.section_id=e.section_id
               WHERE e.tenant_id=:tenant AND e.institution_id=:institution AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL /*ONLY*/
            ), correction AS MATERIALIZED (
              SELECT DISTINCT ON (c.attendance_entry_id) c.attendance_entry_id, c.new_status
                FROM app.attendance_correction c
                JOIN app.attendance_correction_request r ON r.tenant_id=c.tenant_id
                     AND r.attendance_correction_request_id=c.attendance_correction_request_id
               WHERE c.tenant_id=:tenant AND c.institution_id=:institution AND r.status='APPROVED' AND r.applied_at IS NOT NULL
               ORDER BY c.attendance_entry_id, r.applied_at DESC, c.created_at DESC
            ), mark AS MATERIALIZED (
              SELECT t.enrollment_id, s.attendance_date, COALESCE(c.new_status, a.status)='PRESENT' AS present
                FROM target t
                JOIN app.attendance_entry a ON a.tenant_id=:tenant AND a.institution_id=:institution AND a.enrollment_id=t.enrollment_id
                JOIN app.attendance_session s ON s.tenant_id=a.tenant_id AND s.institution_id=a.institution_id
                     AND s.attendance_session_id=a.attendance_session_id AND s.academic_year=a.academic_year
                LEFT JOIN correction c ON c.attendance_entry_id=a.attendance_entry_id
               WHERE s.held_status='HELD' AND s.submitted_at IS NOT NULL
                 AND COALESCE(c.new_status, a.status) IN ('PRESENT','ABSENT','ON_APPROVED_LEAVE')
            ), percentage AS (
              SELECT enrollment_id, round(100.0*count(*) FILTER (WHERE present)/count(*), 2) AS value FROM mark GROUP BY enrollment_id
            ), day_off AS MATERIALIZED (
              SELECT d.day::date AS day FROM generate_series(CAST(:today AS date)-120, CAST(:today AS date), interval '1 day') AS d(day)
               WHERE EXISTS (SELECT 1 FROM app.academic_calendar_event h
                       WHERE h.tenant_id=:tenant AND h.event_type IN ('LOCAL_HOLIDAY','UNIVERSITY_HOLIDAY')
                         AND (h.institution_id=:institution OR (h.institution_id IS NULL AND h.source_level='UNIVERSITY'))
                         AND d.day::date BETWEEN h.start_date AND h.end_date)
                  OR EXISTS (SELECT 1 FROM app.weekly_off_rule w
                       WHERE w.tenant_id=:tenant AND w.institution_id=:institution AND w.day_type='OFF'
                         AND w.day_of_week=extract(isodow FROM d.day)
                         AND d.day::date>=w.effective_from AND (w.effective_to IS NULL OR d.day::date<=w.effective_to)
                         AND (w.occurrence='ALL' OR (w.occurrence='ODD' AND ((extract(day FROM d.day)::int-1)/7+1) % 2=1)
                              OR (w.occurrence='EVEN' AND ((extract(day FROM d.day)::int-1)/7+1) % 2=0)))
            ), day AS (
              SELECT m.enrollment_id, m.attendance_date, bool_or(m.present) AS present
                FROM mark m
               WHERE m.attendance_date>=CAST(:today AS date)-120 AND m.attendance_date<=CAST(:today AS date)
                 AND NOT EXISTS (SELECT 1 FROM day_off o WHERE o.day=m.attendance_date)
               GROUP BY m.enrollment_id, m.attendance_date
            ), absent_row AS (
              SELECT enrollment_id, count(*)::int AS days
                FROM (SELECT d.enrollment_id, d.attendance_date, d.present,
                             max(d.attendance_date) FILTER (WHERE d.present) OVER (PARTITION BY d.enrollment_id) AS last_present
                        FROM day d) x
               WHERE NOT x.present AND (x.last_present IS NULL OR x.attendance_date>x.last_present)
               GROUP BY enrollment_id
            ), paper AS (
              SELECT DISTINCT ON (t.enrollment_id, co.subject_id) t.enrollment_id, sub.subject_name,
                     COALESCE(m.is_absent OR COALESCE(m.moderated_marks, m.marks_obtained)<sch.pass_marks, false) AS low
                FROM target t
                JOIN app.exam_mark m ON m.tenant_id=:tenant AND m.student_profile_id=t.student_profile_id AND m.status='APPROVED'
                JOIN app.exam_schedule sch ON sch.tenant_id=m.tenant_id AND sch.exam_schedule_id=m.exam_schedule_id
                JOIN app.exam_cycle ec ON ec.tenant_id=sch.tenant_id AND ec.exam_cycle_id=sch.exam_cycle_id
                     AND ec.institution_id=:institution AND ec.academic_session_id=t.academic_session_id
                JOIN app.course_offering co ON co.tenant_id=sch.tenant_id AND co.course_offering_id=sch.course_offering_id
                     AND co.class_id IS NOT DISTINCT FROM t.class_id AND co.semester_id IS NOT DISTINCT FROM t.semester_id
                JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
               WHERE EXISTS (SELECT 1 FROM app.result_publication pub
                              WHERE pub.tenant_id=:tenant AND pub.institution_id=:institution AND pub.exam_cycle_id=ec.exam_cycle_id
                                AND pub.status='PUBLISHED' AND (pub.section_id IS NULL OR pub.section_id=t.section_id))
                  OR EXISTS (SELECT 1 FROM app.report_card rc
                              WHERE rc.tenant_id=:tenant AND rc.institution_id=:institution AND rc.student_profile_id=t.student_profile_id
                                AND rc.academic_session_id=ec.academic_session_id AND rc.semester_id IS NOT DISTINCT FROM ec.semester_id
                                AND rc.status='PUBLISHED')
               ORDER BY t.enrollment_id, co.subject_id, sch.exam_date DESC, sch.start_time DESC, sch.exam_schedule_id
            ), low AS (
              SELECT enrollment_id, left(string_agg(subject_name, ', ' ORDER BY subject_name), 1000) AS subjects
                FROM paper WHERE low GROUP BY enrollment_id
            ), missed AS (
              SELECT t.enrollment_id, count(*)::int AS works
                FROM target t
                JOIN app.assignment a ON a.tenant_id=:tenant AND a.institution_id=:institution AND a.section_id=t.section_id
                LEFT JOIN app.homework_status hs ON hs.tenant_id=a.tenant_id AND hs.assignment_id=a.assignment_id AND hs.enrollment_id=t.enrollment_id
                LEFT JOIN app.assignment_submission sub ON sub.tenant_id=a.tenant_id AND sub.assignment_id=a.assignment_id
                     AND sub.student_profile_id=t.student_profile_id
               WHERE a.status IN ('PUBLISHED','CLOSED') AND a.due_at<=now() AND a.due_at>now()-interval '30 days'
                 AND (a.due_at AT TIME ZONE :zone)::date>=t.started_on
                 AND CASE WHEN t.class_id IS NOT NULL THEN COALESCE(hs.status='NOT_SUBMITTED', false) ELSE sub.submission_id IS NULL END
               GROUP BY t.enrollment_id
            ), result AS (
              SELECT t.enrollment_id, p.value AS percent,
                     CASE WHEN p.value<:critical THEN 'CRITICAL' WHEN p.value<:warning THEN 'WARNING' ELSE 'NORMAL' END AS level,
                     COALESCE(ab.days, 0) AS absent_days, l.subjects, COALESCE(mi.works, 0) AS missed
                FROM target t
                LEFT JOIN percentage p ON p.enrollment_id=t.enrollment_id
                LEFT JOIN absent_row ab ON ab.enrollment_id=t.enrollment_id
                LEFT JOIN low l ON l.enrollment_id=t.enrollment_id
                LEFT JOIN missed mi ON mi.enrollment_id=t.enrollment_id
            )
            INSERT INTO app.risk_flag AS f (tenant_id, risk_flag_id, institution_id, enrollment_id, attendance_percent, attendance_level,
                   continuous_absence, absent_days_in_row, low_marks, low_mark_subjects, missed_assignments_30d, academic_risk,
                   computed_at, created_by, updated_by)
            SELECT CAST(:tenant AS uuid), gen_random_uuid(), CAST(:institution AS uuid), r.enrollment_id, r.percent, r.level,
                   r.absent_days>=:absentDays, r.absent_days, r.subjects IS NOT NULL, r.subjects, r.missed,
                   r.level<>'NORMAL' OR r.absent_days>=:absentDays OR r.subjects IS NOT NULL OR r.missed>=:missedLimit,
                   now(), CAST(:actor AS uuid), CAST(:actor AS uuid)
              FROM result r ORDER BY r.enrollment_id
            ON CONFLICT (tenant_id, enrollment_id) DO UPDATE SET
                   previous_attendance_level = CASE WHEN f.attendance_percent IS NOT NULL AND EXCLUDED.attendance_percent IS NOT NULL
                        AND f.attendance_level<>EXCLUDED.attendance_level THEN f.attendance_level ELSE f.previous_attendance_level END,
                   level_changed_at = CASE WHEN f.attendance_percent IS NOT NULL AND EXCLUDED.attendance_percent IS NOT NULL
                        AND f.attendance_level<>EXCLUDED.attendance_level THEN clock_timestamp() ELSE f.level_changed_at END,
                   institution_id=EXCLUDED.institution_id, attendance_percent=EXCLUDED.attendance_percent,
                   attendance_level=EXCLUDED.attendance_level, continuous_absence=EXCLUDED.continuous_absence,
                   absent_days_in_row=EXCLUDED.absent_days_in_row, low_marks=EXCLUDED.low_marks,
                   low_mark_subjects=EXCLUDED.low_mark_subjects, missed_assignments_30d=EXCLUDED.missed_assignments_30d,
                   academic_risk=EXCLUDED.academic_risk, computed_at=EXCLUDED.computed_at, updated_by=EXCLUDED.updated_by
             WHERE (f.institution_id, f.attendance_percent, f.attendance_level, f.continuous_absence, f.absent_days_in_row, f.low_marks,
                    f.low_mark_subjects, f.missed_assignments_30d, f.academic_risk)
                   IS DISTINCT FROM
                   (EXCLUDED.institution_id, EXCLUDED.attendance_percent, EXCLUDED.attendance_level, EXCLUDED.continuous_absence,
                    EXCLUDED.absent_days_in_row, EXCLUDED.low_marks, EXCLUDED.low_mark_subjects, EXCLUDED.missed_assignments_30d, EXCLUDED.academic_risk)
            """;
}
