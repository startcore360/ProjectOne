package com.edu360.api.academic;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * WHAT: the published results one student may see (student portal, parent portal), as one list.
 *
 * HOW: three sources, newest first, each row in the same shape:
 *   1. EXAM        - legacy D4 results (app.result + app.result_publication by exam).
 *   2. EXAM        - an exam cycle published through D5 publishResults (BLK-09, migration 155):
 *                    the student's APPROVED marks on that cycle's papers.
 *   3. REPORT_CARD - a PUBLISHED yearly report card (school: per academic session, college: per
 *                    semester) with the student's APPROVED marks of that term.
 *
 * WHY: the marks screens write app.exam_mark (T7 model) while the portals only read the D4 tables,
 * so nothing published from the marks the school actually entered ever reached a parent. The caller
 * must already have proven the student is the actor's own record or linked child and authorized
 * RESULT_VIEW_OWN; this class never authorizes.
 */
@Component
public class PublishedResultsReader {

    private final JdbcTemplate jdbc;
    private final GradeLookup grades;

    public PublishedResultsReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.grades = new GradeLookup(jdbc);
    }

    /** Adds grade_label to every subject line from its own percentage (FN-10). Absent lines get none. */
    public Map<String, Object> withLineGrades(Map<String, Object> row, UUID tenantId, UUID institutionId) {
        Object lines = row.get("lines");
        if (!(lines instanceof List<?> list)) return row;
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> raw)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> line = (Map<String, Object>) raw;
            BigDecimal marks = decimal(line.get("marks_obtained"));
            BigDecimal max = decimal(line.get("max_marks"));
            BigDecimal pct = Boolean.TRUE.equals(line.get("is_absent")) || marks == null || max == null || max.signum() == 0
                    ? null : marks.multiply(BigDecimal.valueOf(100)).divide(max, 2, RoundingMode.HALF_UP);
            line.put("grade_label", grades.gradeFor(tenantId, institutionId, pct));
        }
        return row;
    }

    public List<Map<String, Object>> forStudent(UUID tenantId, UUID institutionId, UUID studentProfileId) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> legacy : jdbc.queryForList("""
                SELECT r.result_id AS item_key,e.exam_name,r.total_marks,r.max_total_marks,r.percentage,
                       r.overall_outcome,r.semester_gpa,r.cgpa,r.calculated_at,pub.published_at
                  FROM app.student_enrollment en
                  JOIN app.result r ON r.tenant_id=en.tenant_id AND r.enrollment_id=en.enrollment_id
                  JOIN app.exam e ON e.tenant_id=r.tenant_id AND e.institution_id=r.institution_id AND e.exam_id=r.exam_id
                  JOIN app.result_publication pub ON pub.tenant_id=r.tenant_id AND pub.exam_id=r.exam_id
                       AND pub.institution_id=r.institution_id AND pub.status='PUBLISHED'
                       AND (pub.section_id IS NULL OR pub.section_id=en.section_id)
                 WHERE en.tenant_id=? AND en.institution_id=? AND en.student_profile_id=? AND r.institution_id=en.institution_id
                   AND en.outcome='IN_PROGRESS' AND r.status='PUBLISHED'
                """, tenantId, institutionId, studentProfileId)) {
            Map<String, Object> row = new LinkedHashMap<>(legacy);
            row.put("kind", "EXAM");
            row.put("lines", List.of());
            rows.add(row);
        }

        for (Map<String, Object> cycle : jdbc.queryForList("""
                SELECT DISTINCT ON (ec.exam_cycle_id) pub.result_publication_id AS item_key, ec.exam_cycle_id,
                       ec.cycle_name AS exam_name, pub.published_at
                  FROM app.result_publication pub
                  JOIN app.exam_cycle ec ON ec.tenant_id=pub.tenant_id AND ec.exam_cycle_id=pub.exam_cycle_id
                  JOIN app.student_enrollment en ON en.tenant_id=ec.tenant_id AND en.institution_id=ec.institution_id
                       AND en.academic_session_id=ec.academic_session_id AND en.student_profile_id=?
                 WHERE pub.tenant_id=? AND pub.institution_id=? AND pub.status='PUBLISHED'
                   AND (pub.section_id IS NULL OR pub.section_id=en.section_id)
                 ORDER BY ec.exam_cycle_id, pub.published_at DESC
                """, studentProfileId, tenantId, institutionId)) {
            List<Map<String, Object>> lines = cycleLines(tenantId, studentProfileId, (UUID) cycle.get("exam_cycle_id"));
            if (lines.isEmpty()) continue;
            Map<String, Object> exam = summarise(cycle, "EXAM", lines);
            exam.put("grade_letter", grades.gradeFor(tenantId, institutionId, (BigDecimal) exam.get("percentage")));
            rows.add(withLineGrades(exam, tenantId, institutionId));
        }

        for (Map<String, Object> card : jdbc.queryForList("""
                SELECT rc.report_card_id AS item_key, rc.report_card_id, rc.academic_session_id, rc.semester_id,
                       rc.grade_letter, rc.published_at,
                       'Report card ' || asess.session_label || COALESCE(' - ' || sm.label, '') AS exam_name
                  FROM app.report_card rc
                  JOIN app.academic_session asess ON asess.tenant_id=rc.tenant_id AND asess.academic_session_id=rc.academic_session_id
                  LEFT JOIN app.semester sm ON sm.tenant_id=rc.tenant_id AND sm.semester_id=rc.semester_id
                 WHERE rc.tenant_id=? AND rc.institution_id=? AND rc.student_profile_id=? AND rc.status='PUBLISHED'
                """, tenantId, institutionId, studentProfileId)) {
            List<Map<String, Object>> lines = termLines(tenantId, institutionId, studentProfileId,
                    (UUID) card.get("academic_session_id"), (UUID) card.get("semester_id"));
            Map<String, Object> row = summarise(card, "REPORT_CARD", lines);
            row.remove("academic_session_id");
            row.remove("semester_id");
            // The card's overall grade is the one frozen at publish (rc.grade_letter); subject grades are shown live.
            rows.add(withLineGrades(row, tenantId, institutionId));
        }

        rows.sort(Comparator.comparing((Map<String, Object> r) -> instant(r.get("published_at"))).reversed());
        return rows;
    }

    /** The student's APPROVED marks on the papers of one exam cycle for their own class, one line per paper. */
    public List<Map<String, Object>> cycleLines(UUID tenantId, UUID studentProfileId, UUID examCycleId) {
        return jdbc.queryForList("""
                SELECT sub.subject_name, es.max_marks, es.pass_marks, em.is_absent,
                       COALESCE(em.moderated_marks, em.marks_obtained) AS marks_obtained
                  FROM app.exam_schedule es
                  JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
                  JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
                  JOIN app.exam_mark em ON em.tenant_id=es.tenant_id AND em.exam_schedule_id=es.exam_schedule_id
                       AND em.student_profile_id=? AND em.status='APPROVED'
                 WHERE es.tenant_id=? AND es.exam_cycle_id=?
                   AND EXISTS (SELECT 1 FROM app.exam_cycle ec
                                 JOIN app.student_enrollment e ON e.tenant_id=ec.tenant_id AND e.institution_id=ec.institution_id
                                      AND e.academic_session_id=ec.academic_session_id AND e.student_profile_id=em.student_profile_id
                                 JOIN app.section s ON s.tenant_id=e.tenant_id AND s.institution_id=e.institution_id
                                      AND s.section_id=e.section_id
                                WHERE ec.tenant_id=es.tenant_id AND ec.exam_cycle_id=es.exam_cycle_id
                                  AND (s.class_id=co.class_id OR s.semester_id=co.semester_id))
                 ORDER BY sub.subject_name
                """, studentProfileId, tenantId, examCycleId);
    }

    /**
     * The student's APPROVED marks for every paper of the term (school: academic session with no
     * semester; college: the semester), one line per paper, grouped by subject name.
     */
    public List<Map<String, Object>> termLines(UUID tenantId, UUID institutionId, UUID studentProfileId,
                                               UUID academicSessionId, UUID semesterId) {
        return jdbc.queryForList("""
                SELECT ec.cycle_name, sub.subject_name, es.max_marks, es.pass_marks, em.is_absent,
                       COALESCE(em.moderated_marks, em.marks_obtained) AS marks_obtained
                  FROM app.exam_schedule es
                  JOIN app.exam_cycle ec ON ec.tenant_id=es.tenant_id AND ec.exam_cycle_id=es.exam_cycle_id
                  JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
                  JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
                  JOIN app.exam_mark em ON em.tenant_id=es.tenant_id AND em.exam_schedule_id=es.exam_schedule_id
                       AND em.student_profile_id=? AND em.status='APPROVED'
                 WHERE es.tenant_id=? AND ec.institution_id=? AND ec.academic_session_id=?
                   AND ec.semester_id IS NOT DISTINCT FROM ?
                   -- only papers of the student's own class (school) or semester (college) that session
                   AND EXISTS (SELECT 1 FROM app.student_enrollment e
                                 JOIN app.section s ON s.tenant_id=e.tenant_id AND s.institution_id=e.institution_id
                                      AND s.section_id=e.section_id
                                WHERE e.tenant_id=es.tenant_id AND e.institution_id=ec.institution_id
                                  AND e.student_profile_id=em.student_profile_id
                                  AND e.academic_session_id=ec.academic_session_id
                                  AND (s.class_id=co.class_id OR s.semester_id=co.semester_id))
                 ORDER BY ec.start_date, sub.subject_name
                """, studentProfileId, tenantId, institutionId, academicSessionId, semesterId);
    }

    /** Totals over the lines: absent counts as 0; PASS only when every paper is passed. */
    public static Map<String, Object> summarise(Map<String, Object> head, String kind, List<Map<String, Object>> lines) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal max = BigDecimal.ZERO;
        boolean allPassed = !lines.isEmpty();
        List<Map<String, Object>> shaped = new ArrayList<>();
        for (Map<String, Object> line : lines) {
            BigDecimal marks = decimal(line.get("marks_obtained"));
            BigDecimal lineMax = decimal(line.get("max_marks"));
            BigDecimal pass = decimal(line.get("pass_marks"));
            boolean absent = Boolean.TRUE.equals(line.get("is_absent"));
            boolean passed = !absent && marks != null && pass != null && marks.compareTo(pass) >= 0;
            total = total.add(marks == null ? BigDecimal.ZERO : marks);
            max = max.add(lineMax == null ? BigDecimal.ZERO : lineMax);
            allPassed &= passed;
            Map<String, Object> out = new LinkedHashMap<>();
            if (line.get("cycle_name") != null) out.put("exam_name", line.get("cycle_name"));
            out.put("subject_name", line.get("subject_name"));
            out.put("marks_obtained", absent ? null : marks);
            out.put("max_marks", lineMax);
            out.put("pass_marks", pass);
            out.put("is_absent", absent);
            out.put("is_pass", passed);
            shaped.add(out);
        }
        Map<String, Object> row = new LinkedHashMap<>(head);
        row.put("kind", kind);
        row.put("total_marks", total);
        row.put("max_total_marks", max);
        row.put("percentage", max.signum() == 0 ? null : total.multiply(BigDecimal.valueOf(100)).divide(max, 2, RoundingMode.HALF_UP));
        row.put("overall_outcome", lines.isEmpty() ? null : allPassed ? "PASS" : "FAIL");
        row.putIfAbsent("semester_gpa", null);
        row.putIfAbsent("cgpa", null);
        row.putIfAbsent("calculated_at", head.get("published_at"));
        row.put("lines", shaped);
        row.remove("exam_cycle_id");
        return row;
    }

    private static BigDecimal decimal(Object value) {
        if (value == null) return null;
        if (value instanceof BigDecimal d) return d;
        return new BigDecimal(value.toString());
    }

    private static Instant instant(Object value) {
        if (value instanceof Timestamp t) return t.toInstant();
        if (value instanceof Instant i) return i;
        if (value instanceof java.time.OffsetDateTime o) return o.toInstant();
        return Instant.EPOCH;
    }
}
