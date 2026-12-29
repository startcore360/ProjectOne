package com.edu360.api.academic;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.learning.LearningAccess;
import com.edu360.api.student.TeacherSectionAccess;
import com.edu360.api.tenant.TenantContext;

/**
 * WHAT: results analysis of one exam cycle, per subject and per class section (action RESULT_VIEW).
 *
 * HOW: only APPROVED marks of sections whose result for the cycle is PUBLISHED are counted; drafts and withdrawn
 * publications never reach a figure. Who sees what: a teacher role the sections and subjects they teach (a class
 * teacher their whole class), a department role the subjects of its department, every other role the institution
 * it is authorized for. An absent paper counts as 0 in totals (TPA-29) and passes nothing.
 */
@Service
public class ResultAnalysisService {
    private final JdbcTemplate jdbc;
    private final LearningAccess access;
    private final TeacherSectionAccess teachers;

    public ResultAnalysisService(JdbcTemplate jdbc, LearningAccess access, TeacherSectionAccess teachers) {
        this.jdbc = jdbc;
        this.access = access;
        this.teachers = teachers;
    }

    /** One paper of one student. {@code marked} is false while there is no approved mark. */
    private record Line(UUID sectionId, String classLabel, UUID student, UUID subjectId, String subjectName,
                        BigDecimal max, BigDecimal pass, boolean published, boolean marked, boolean absent, BigDecimal marks) {}

    /** One student's total within one group of papers. */
    private record Total(BigDecimal percentage, boolean passed, boolean absentAny, boolean absentAll) {}

    @Transactional(readOnly = true)
    public Map<String, Object> analysis(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID examCycleId, UUID sectionId) {
        UUID department = access.authorizeList(tenantId, actor, institutionId, "RESULT_VIEW");

        List<Map<String, Object>> cycles = jdbc.query("""
                SELECT ec.exam_cycle_id, ec.cycle_name, ec.academic_session_id
                  FROM app.exam_cycle ec
                 WHERE ec.tenant_id=? AND ec.institution_id=?
                   AND EXISTS (SELECT 1 FROM app.result_publication rp WHERE rp.tenant_id=ec.tenant_id
                                 AND rp.institution_id=ec.institution_id AND rp.exam_cycle_id=ec.exam_cycle_id
                                 AND rp.status='PUBLISHED')
                 ORDER BY ec.start_date DESC, ec.cycle_name
                """, (rs, n) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("examCycleId", rs.getObject(1, UUID.class));
            row.put("examName", rs.getString(2));
            row.put("sessionId", rs.getObject(3, UUID.class));
            return row;
        }, tenantId, institutionId);

        Map<String, Object> chosen = examCycleId == null ? cycles.stream().findFirst().orElse(null)
                : cycles.stream().filter(c -> examCycleId.equals(c.get("examCycleId"))).findFirst()
                        .orElseThrow(() -> new ResourceNotFoundException("There are no published results for this exam."));
        List<Line> lines = chosen == null ? List.of()
                : lines(tenantId, actor, institutionId, (UUID) chosen.get("examCycleId"), (UUID) chosen.get("sessionId"), department);

        Map<UUID, Map<String, Object>> classOptions = new LinkedHashMap<>();
        for (Line line : lines) {
            Map<String, Object> option = classOptions.computeIfAbsent(line.sectionId(), id -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("sectionId", id);
                row.put("classLabel", line.classLabel());
                row.put("published", false);
                return row;
            });
            if (line.published()) option.put("published", true);
        }

        List<Line> counted = lines.stream()
                .filter(l -> l.published() && l.marked() && (sectionId == null || sectionId.equals(l.sectionId())))
                .toList();
        GradeLookup lookup = new GradeLookup(jdbc);
        Map<BigDecimal, String> memo = new java.util.HashMap<>();
        Function<BigDecimal, String> grade = pct -> memo.computeIfAbsent(pct, p -> lookup.gradeFor(tenantId, institutionId, p));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("exams", cycles.stream().map(c -> Map.of("examCycleId", c.get("examCycleId"), "examName", c.get("examName"))).toList());
        body.put("examCycleId", chosen == null ? null : chosen.get("examCycleId"));
        body.put("limited", department != null || teachers.isRestricted());
        body.put("classOptions", new ArrayList<>(classOptions.values()));
        body.put("summary", counted.isEmpty() ? null : figures(counted, grade));
        body.put("subjects", groups(counted, Line::subjectId, "subjectId", "subjectName", Line::subjectName, grade));
        body.put("classes", groups(counted, Line::sectionId, "sectionId", "classLabel", Line::classLabel, grade));
        return body;
    }

    private List<Line> lines(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID cycleId, UUID sessionId, UUID department) {
        List<Object> args = new ArrayList<>(List.of(tenantId, institutionId, sessionId, cycleId));
        StringBuilder visible = new StringBuilder();
        if (department != null) {
            visible.append(" AND pr.department_id = ?");
            args.add(department);
        }
        if (teachers.isRestricted()) {
            visible.append(" AND (").append(TaughtSections.TEACHES_ENROLMENT.replace(
                    "al.course_offering_id = ?", "al.course_offering_id = es.course_offering_id"));
            args.add(actor.userAccountId());
            if ("CLASS_TEACHER".equals(TenantContext.currentActiveRoleCode())) {
                visible.append(" OR e.section_id = ANY (?)");
                args.add(teachers.classTeacherSections(tenantId, actor.userAccountId()).toArray(new UUID[0]));
            }
            visible.append(")");
        }
        return jdbc.query("""
                WITH enrolled AS (
                    SELECT DISTINCT ON (en.student_profile_id) en.tenant_id, en.enrollment_id, en.student_profile_id, en.section_id
                      FROM app.student_enrollment en
                     WHERE en.tenant_id=? AND en.institution_id=? AND en.academic_session_id=? AND en.section_id IS NOT NULL
                     ORDER BY en.student_profile_id, (en.ended_on IS NULL) DESC, en.started_on DESC
                )
                SELECT e.section_id,
                       concat_ws(' ', COALESCE(sc.class_name, concat_ws(' - ', pr.program_name, sm.label)), s.section_name),
                       e.student_profile_id, sub.subject_id, sub.subject_name, es.max_marks, es.pass_marks,
                       EXISTS (SELECT 1 FROM app.result_publication rp WHERE rp.tenant_id=s.tenant_id
                                 AND rp.institution_id=s.institution_id AND rp.exam_cycle_id=es.exam_cycle_id
                                 AND rp.status='PUBLISHED' AND (rp.section_id IS NULL OR rp.section_id=s.section_id)),
                       em.exam_mark_id IS NOT NULL, COALESCE(em.is_absent, false),
                       COALESCE(em.moderated_marks, em.marks_obtained)
                  FROM enrolled e
                  JOIN app.section s ON s.tenant_id=e.tenant_id AND s.section_id=e.section_id
                  JOIN app.exam_schedule es ON es.tenant_id=e.tenant_id AND es.exam_cycle_id=?
                  JOIN app.course_offering co ON co.tenant_id=es.tenant_id AND co.course_offering_id=es.course_offering_id
                       AND co.institution_id=s.institution_id AND (co.class_id=s.class_id OR co.semester_id=s.semester_id)
                  JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=s.tenant_id AND sc.class_id=s.class_id
                  LEFT JOIN app.semester sm ON sm.tenant_id=s.tenant_id AND sm.semester_id=s.semester_id
                  LEFT JOIN app.program_year py ON py.tenant_id=sm.tenant_id AND py.program_year_id=sm.program_year_id
                  LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
                  LEFT JOIN app.exam_mark em ON em.tenant_id=es.tenant_id AND em.exam_schedule_id=es.exam_schedule_id
                       AND em.student_profile_id=e.student_profile_id AND em.status='APPROVED'
                 WHERE true
                """ + visible + " ORDER BY sc.display_order NULLS LAST, 2, sub.subject_name",
                (rs, n) -> new Line(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                        rs.getObject(4, UUID.class), rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7),
                        rs.getBoolean(8), rs.getBoolean(9), rs.getBoolean(10), rs.getBigDecimal(11)),
                args.toArray());
    }

    private static List<Map<String, Object>> groups(List<Line> lines, Function<Line, UUID> key, String idName, String labelName,
            Function<Line, String> label, Function<BigDecimal, String> grade) {
        List<Map<String, Object>> out = new ArrayList<>();
        lines.stream().collect(Collectors.groupingBy(key, LinkedHashMap::new, Collectors.toList())).forEach((id, group) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put(idName, id);
            row.put(labelName, label.apply(group.get(0)));
            row.putAll(figures(group, grade));
            out.add(row);
        });
        return out;
    }

    /** Students, absent, pass %, average, highest, lowest (all percentages) and grade spread of one group of papers. */
    private static Map<String, Object> figures(List<Line> lines, Function<BigDecimal, String> grade) {
        List<Total> totals = lines.stream().collect(Collectors.groupingBy(Line::student)).values().stream()
                .map(ResultAnalysisService::total).toList();
        BigDecimal count = BigDecimal.valueOf(totals.size());
        BigDecimal sum = totals.stream().map(Total::percentage).reduce(BigDecimal.ZERO, BigDecimal::add);
        long passed = totals.stream().filter(Total::passed).count();

        // Highest band first: a grade is placed by the best percentage that earned it.
        Map<String, List<BigDecimal>> spread = new LinkedHashMap<>();
        totals.stream().filter(t -> !t.absentAll()).map(Total::percentage).sorted(java.util.Comparator.reverseOrder()).forEach(pct -> {
            String label = grade.apply(pct);
            if (label != null) spread.computeIfAbsent(label, g -> new ArrayList<>()).add(pct);
        });

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("students", totals.size());
        row.put("absent", totals.stream().filter(Total::absentAny).count());
        row.put("passPercent", BigDecimal.valueOf(passed * 100).divide(count, 2, RoundingMode.HALF_UP));
        row.put("average", sum.divide(count, 2, RoundingMode.HALF_UP));
        row.put("highest", totals.stream().map(Total::percentage).max(BigDecimal::compareTo).orElse(null));
        row.put("lowest", totals.stream().map(Total::percentage).min(BigDecimal::compareTo).orElse(null));
        row.put("grades", spread.entrySet().stream().map(e -> Map.of("grade", e.getKey(), "students", e.getValue().size())).toList());
        return row;
    }

    private static Total total(List<Line> papers) {
        BigDecimal marks = BigDecimal.ZERO;
        BigDecimal max = BigDecimal.ZERO;
        boolean passed = true;
        boolean absentAny = false;
        boolean absentAll = true;
        for (Line paper : papers) {
            BigDecimal obtained = paper.absent() || paper.marks() == null ? BigDecimal.ZERO : paper.marks();
            marks = marks.add(obtained);
            max = max.add(paper.max());
            passed &= !paper.absent() && paper.marks() != null && obtained.compareTo(paper.pass()) >= 0;
            absentAny |= paper.absent();
            absentAll &= paper.absent();
        }
        return new Total(marks.multiply(BigDecimal.valueOf(100)).divide(max, 2, RoundingMode.HALF_UP), passed, absentAny, absentAll);
    }
}
