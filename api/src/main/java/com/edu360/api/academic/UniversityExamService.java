package com.edu360.api.academic;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * University exams (EXAM_SCHEDULE_UNIVERSITY, D1 WF-18): the Controller of Examinations plans one exam for many
 * colleges of the university. Each college gets its own exam cycle, so marks, hall tickets and results work as for any
 * other cycle; the cycles share one university_exam_id.
 *
 * <p>Colleges are matched by programme code and semester number, papers by subject code. What cannot be matched is
 * listed before anything is saved. Saving is all or nothing: unmatched items stop it unless the Controller has said to
 * leave them out. Standalone tenants and colleges whose own university is outside EDU 360 never take part.
 */
@Service
public class UniversityExamService {
    static final String ACTION = "EXAM_SCHEDULE_UNIVERSITY";
    private static final int MOST_PAPERS = 60;
    /** Colleges that can sit an exam of this university. Alias i. */
    private static final String COLLEGES = """
              FROM app.institution i
              JOIN app.tenant_local t ON t.tenant_id=i.tenant_id AND t.tenant_type='UNIVERSITY_GROUP'
             WHERE i.tenant_id=? AND i.institution_type='COLLEGE' AND NOT i.external_university_mode
               AND i.status NOT IN ('BLOCKED','ARCHIVED')
            """;
    /** Subjects taught in a semester, with the programme, semester and academic year they belong to. */
    private static final String TAUGHT = """
              FROM app.course_offering co
              JOIN app.subject sub ON sub.tenant_id=co.tenant_id AND sub.subject_id=co.subject_id AND sub.status='ACTIVE'
              JOIN app.semester sem ON sem.tenant_id=co.tenant_id AND sem.semester_id=co.semester_id
              JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
              JOIN app.program p ON p.tenant_id=py.tenant_id AND p.program_id=py.program_id AND p.status='ACTIVE'
              JOIN app.academic_session ses ON ses.tenant_id=co.tenant_id AND ses.academic_session_id=co.academic_session_id AND ses.status<>'CLOSED'
             WHERE co.tenant_id=? AND co.institution_id=?
            """;

    private final JdbcTemplate jdbc;
    private final ExamSetupAccess access;
    private final ExaminationService exams;
    private final AuditLogService audit;

    public UniversityExamService(JdbcTemplate jdbc, ExamSetupAccess access, ExaminationService exams, AuditLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.exams = exams;
        this.audit = audit;
    }

    public record PaperRequest(String subjectCode, LocalDate examDate, LocalTime startTime, LocalTime endTime,
            BigDecimal maxMarks, BigDecimal passMarks) {}
    /** {@code leaveOutUnmatched}: the Controller has seen what could not be matched and wants the rest saved. */
    public record ExamRequest(String name, LocalDate startDate, LocalDate endDate, String programCode, Integer semesterNumber,
            List<UUID> institutionIds, List<PaperRequest> papers, boolean leaveOutUnmatched) {}

    private record College(UUID id, String name) {}
    private record Taught(UUID offeringId, UUID sessionId, String sessionLabel, boolean own, UUID semesterId, String code, String subjectName) {}
    private record Problem(UUID institutionId, String institutionName, String subjectCode, String reason) {}
    private record Match(College college, UUID sessionId, String sessionLabel, UUID semesterId, Map<String, Taught> papers) {}
    private record Plan(List<Match> matches, List<Problem> problems) {}

    /** The choices of the form: colleges, and what they teach by programme and semester. */
    @Transactional(readOnly = true)
    public Map<String, Object> options(UUID tenantId, TenantPrincipal actor) {
        List<College> colleges = allowed(tenantId, actor);
        Map<String, Map<String, Object>> courses = new java.util.TreeMap<>();
        for (College college : colleges) {
            jdbc.query("SELECT DISTINCT upper(p.program_code), p.program_name, sem.semester_number, upper(sub.subject_code), sub.subject_name" + TAUGHT,
                    (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                        String program = rs.getString(1), subject = rs.getString(4);
                        int semester = rs.getInt(3);
                        Map<String, Object> course = courses.computeIfAbsent(program + String.format("/%03d", semester), key -> new LinkedHashMap<>());
                        course.putIfAbsent("programCode", program);
                        course.putIfAbsent("programName", rs.getString(2));
                        course.putIfAbsent("semesterNumber", semester);
                        @SuppressWarnings("unchecked")
                        Map<String, String> subjects = (Map<String, String>) course.computeIfAbsent("subjects", key -> new java.util.TreeMap<String, String>());
                        subjects.putIfAbsent(subject, rs.getString(5));
                    }, tenantId, college.id());
        }
        List<Map<String, Object>> choices = courses.values().stream().map(course -> {
            Map<String, Object> row = new LinkedHashMap<>(course);
            row.put("subjects", ((Map<?, ?>) course.get("subjects")).entrySet().stream()
                    .map(e -> Map.of("subjectCode", e.getKey(), "subjectName", e.getValue())).toList());
            return row;
        }).toList();
        return Map.of("colleges", colleges.stream().map(c -> Map.of("institutionId", c.id(), "institutionName", c.name())).toList(), "courses", choices);
    }

    /** The university exams planned so far, newest first. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(UUID tenantId, TenantPrincipal actor) {
        List<UUID> colleges = allowed(tenantId, actor).stream().map(College::id).toList();
        List<Map<String, Object>> cycles = jdbc.queryForList("""
                SELECT c.university_exam_id, c.institution_id, i.institution_name, c.exam_cycle_id, c.cycle_name, c.start_date, c.end_date, c.status,
                       (SELECT count(*) FROM app.exam_schedule es WHERE es.tenant_id=c.tenant_id AND es.exam_cycle_id=c.exam_cycle_id) AS paper_count
                  FROM app.exam_cycle c JOIN app.institution i ON i.tenant_id=c.tenant_id AND i.institution_id=c.institution_id
                 WHERE c.tenant_id=? AND c.university_exam_id IS NOT NULL ORDER BY c.start_date DESC, c.cycle_name, i.institution_name
                """, tenantId);
        Map<Object, Map<String, Object>> groups = new LinkedHashMap<>();
        for (Map<String, Object> cycle : cycles) {
            if (!colleges.contains(cycle.get("institution_id"))) continue;
            Map<String, Object> group = groups.computeIfAbsent(cycle.get("university_exam_id"), id -> {
                Map<String, Object> made = new LinkedHashMap<>();
                made.put("universityExamId", id);
                made.put("name", cycle.get("cycle_name"));
                made.put("startDate", cycle.get("start_date"));
                made.put("endDate", cycle.get("end_date"));
                made.put("colleges", new ArrayList<Map<String, Object>>());
                return made;
            });
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> rows = (List<Map<String, Object>>) group.get("colleges");
            rows.add(Map.of("institutionId", cycle.get("institution_id"), "institutionName", cycle.get("institution_name"),
                    "examCycleId", cycle.get("exam_cycle_id"), "status", cycle.get("status"), "paperCount", cycle.get("paper_count")));
        }
        return List.copyOf(groups.values());
    }

    /** Says what would be created and what cannot be matched. Saves nothing. */
    @Transactional
    public Map<String, Object> check(UUID tenantId, TenantPrincipal actor, ExamRequest request) {
        return answer(plan(tenantId, actor, request));
    }

    @Transactional
    public Map<String, Object> create(UUID tenantId, TenantPrincipal actor, ExamRequest request) {
        Plan plan = plan(tenantId, actor, request);
        if (plan.matches().isEmpty()) {
            throw new BusinessRuleViolationException("EXAM_UNIVERSITY_NO_MATCH", "Nothing was saved. No college could be matched. " + words(plan.problems()));
        }
        if (!plan.problems().isEmpty() && !request.leaveOutUnmatched()) {
            throw new BusinessRuleViolationException("EXAM_UNIVERSITY_NOT_MATCHED", "Nothing was saved. " + words(plan.problems()));
        }
        UUID examId = UUID.randomUUID(), user = actor.userAccountId();
        Map<String, PaperRequest> papers = request.papers().stream().collect(Collectors.toMap(p -> code(p.subjectCode()), p -> p));
        List<Map<String, Object>> created = new ArrayList<>();
        for (Match match : plan.matches()) {
            UUID cycleId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO app.exam_cycle (tenant_id, exam_cycle_id, institution_id, academic_session_id, semester_id, cycle_name, cycle_type,
                        start_date, end_date, status, schedule_owner, university_exam_id, created_by, updated_by)
                    VALUES (?,?,?,?,?,?,'UNIVERSITY',?,?,'DRAFT','CONTROLLER',?,?,?)
                    """, tenantId, cycleId, match.college().id(), match.sessionId(), match.semesterId(), request.name().trim(),
                    request.startDate(), request.endDate(), examId, user, user);
            for (Map.Entry<String, Taught> entry : match.papers().entrySet()) {
                PaperRequest paper = papers.get(entry.getKey());
                jdbc.update("""
                        INSERT INTO app.exam_schedule (tenant_id, exam_schedule_id, exam_cycle_id, course_offering_id, exam_date, start_time, end_time,
                            max_marks, pass_marks, created_by, updated_by) VALUES (?,?,?,?,?,?,?,?,?,?,?)
                        """, tenantId, UUID.randomUUID(), cycleId, entry.getValue().offeringId(), paper.examDate(), paper.startTime(), paper.endTime(),
                        paper.maxMarks(), paper.passMarks(), user, user);
            }
            created.add(Map.of("institutionId", match.college().id(), "institutionName", match.college().name(),
                    "examCycleId", cycleId, "paperCount", match.papers().size()));
        }
        audit.record(new AuditEntry(AuditEventType.CREATE, ACTION, "UNIVERSITY_EXAM", examId, null, null,
                Map.of("name", request.name().trim(), "colleges", created.size(), "leftOut", plan.problems().size()), created.size(), "N", "SUCCESS"));
        return Map.of("universityExamId", examId, "created", created, "notMatched", plan.problems());
    }

    /**
     * Publishes the exam in every college, so students and parents see the dates. All or nothing: every college must
     * still be a draft and have at least one paper. A published exam cannot be changed or deleted.
     */
    @Transactional
    public Map<String, Object> publish(UUID tenantId, TenantPrincipal actor, UUID universityExamId) {
        List<Map<String, Object>> cycles = jdbc.queryForList("""
                SELECT exam_cycle_id, institution_id, status FROM app.exam_cycle WHERE tenant_id=? AND university_exam_id=? ORDER BY exam_cycle_id FOR UPDATE
                """, tenantId, universityExamId);
        if (cycles.isEmpty()) throw new ResourceNotFoundException("University exam not found.");
        for (Map<String, Object> cycle : cycles) access.authorize(tenantId, actor, ACTION, (UUID) cycle.get("institution_id"));
        if (cycles.stream().allMatch(cycle -> "SCHEDULED".equals(cycle.get("status")))) {
            throw new BusinessRuleViolationException("EXAM_UNIVERSITY_ALREADY_PUBLISHED", "This university exam is already published.");
        }
        if (cycles.stream().anyMatch(cycle -> !"DRAFT".equals(cycle.get("status")))) {
            throw new BusinessRuleViolationException("EXAM_UNIVERSITY_NOT_DRAFT",
                    "Nothing was published. The exam is no longer a draft in every college. Reload the page to see its status.");
        }
        // Read after the locks, so a paper removed a moment ago is seen.
        List<String> empty = jdbc.queryForList("""
                SELECT i.institution_name FROM app.exam_cycle c JOIN app.institution i ON i.tenant_id=c.tenant_id AND i.institution_id=c.institution_id
                 WHERE c.tenant_id=? AND c.university_exam_id=?
                   AND NOT EXISTS (SELECT 1 FROM app.exam_schedule es WHERE es.tenant_id=c.tenant_id AND es.exam_cycle_id=c.exam_cycle_id)
                 ORDER BY i.institution_name
                """, String.class, tenantId, universityExamId);
        if (!empty.isEmpty()) {
            throw new BusinessRuleViolationException("EXAM_UNIVERSITY_NO_PAPERS",
                    "Nothing was published. Add at least one paper for: " + String.join(", ", empty) + ".");
        }
        jdbc.update("""
                UPDATE app.exam_cycle SET status='SCHEDULED', updated_at=now(), updated_by=?, row_version=row_version+1
                 WHERE tenant_id=? AND university_exam_id=? AND status='DRAFT'
                """, actor.userAccountId(), tenantId, universityExamId);
        audit.record(new AuditEntry(AuditEventType.EDIT, ACTION, "UNIVERSITY_EXAM", universityExamId, null,
                Map.of("status", "DRAFT"), Map.of("status", "SCHEDULED", "colleges", cycles.size()), cycles.size(), "N", "SUCCESS"));
        return Map.of("universityExamId", universityExamId, "status", "SCHEDULED", "colleges", cycles.size());
    }

    /** Removes the exam from every college, while all of them are drafts and none has marks, hall tickets or results. */
    @Transactional
    public void delete(UUID tenantId, TenantPrincipal actor, UUID universityExamId) {
        List<Map<String, Object>> cycles = jdbc.queryForList("""
                SELECT exam_cycle_id, institution_id FROM app.exam_cycle WHERE tenant_id=? AND university_exam_id=? ORDER BY exam_cycle_id FOR UPDATE
                """, tenantId, universityExamId);
        if (cycles.isEmpty()) throw new ResourceNotFoundException("University exam not found.");
        for (Map<String, Object> cycle : cycles) access.authorize(tenantId, actor, ACTION, (UUID) cycle.get("institution_id"));
        for (Map<String, Object> cycle : cycles) exams.deleteCycle(tenantId, actor, (UUID) cycle.get("exam_cycle_id"), null);
        audit.record(new AuditEntry(AuditEventType.DELETE, ACTION, "UNIVERSITY_EXAM", universityExamId, null,
                Map.of("colleges", cycles.size()), null, cycles.size(), "N", "SUCCESS"));
    }

    // ----------------------------------------------------------------

    /** The colleges the caller may plan for. Refuses a caller who may plan for none. */
    private List<College> allowed(UUID tenantId, TenantPrincipal actor) {
        List<College> colleges = jdbc.query("SELECT i.institution_id, i.institution_name" + COLLEGES + " ORDER BY i.institution_name",
                (rs, n) -> new College(rs.getObject(1, UUID.class), rs.getString(2)), tenantId);
        List<College> mine = colleges.stream().filter(c -> access.can(tenantId, actor, ACTION, c.id())).toList();
        if (mine.isEmpty() && !access.can(tenantId, actor, ACTION, null)) {
            throw new UnauthorizedException("Only the Controller of Examinations can plan university exams.");
        }
        return mine;
    }

    private Plan plan(UUID tenantId, TenantPrincipal actor, ExamRequest request) {
        List<College> mine = allowed(tenantId, actor);
        Map<String, PaperRequest> papers = checkRequest(request);
        Map<UUID, College> known = mine.stream().collect(Collectors.toMap(College::id, c -> c));
        List<Match> matches = new ArrayList<>();
        List<Problem> problems = new ArrayList<>();
        for (UUID id : new LinkedHashSet<>(request.institutionIds())) {
            College college = known.get(id);
            if (college == null) {
                throw new BusinessRuleViolationException("EXAM_UNIVERSITY_COLLEGE", "One of the chosen colleges cannot take part in a university exam. "
                        + "Reload the page and choose again.", "institutionIds");
            }
            List<Taught> taught = jdbc.query("SELECT co.course_offering_id, ses.academic_session_id, ses.session_label, ses.institution_id IS NOT NULL,"
                    + " sem.semester_id, upper(sub.subject_code), sub.subject_name" + TAUGHT
                    + " AND upper(p.program_code)=? AND sem.semester_number=? AND ses.start_date<=? AND ses.end_date>=?",
                    (rs, n) -> new Taught(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBoolean(4),
                            rs.getObject(5, UUID.class), rs.getString(6), rs.getString(7)),
                    tenantId, id, code(request.programCode()), request.semesterNumber(), request.startDate(), request.endDate());
            if (taught.isEmpty()) {
                problems.add(new Problem(id, college.name(), null, "Programme " + code(request.programCode()) + ", semester " + request.semesterNumber()
                        + " has no subjects here in an academic year that covers these dates."));
                continue;
            }
            // Normally one academic year fits. If a college year and a university year both do, the one that teaches more
            // of these subjects is used, then the college's own.
            List<Taught> year = taught.stream().collect(Collectors.groupingBy(Taught::sessionId)).values().stream()
                    .max(Comparator.<List<Taught>>comparingLong(rows -> rows.stream().filter(r -> papers.containsKey(r.code())).count())
                            .thenComparing(rows -> rows.get(0).own())
                            .thenComparing(rows -> rows.get(0).sessionId())).orElseThrow();
            Map<String, Taught> byCode = new HashMap<>();
            year.forEach(row -> byCode.put(row.code(), row));
            Map<String, Taught> found = new LinkedHashMap<>();
            for (String wanted : papers.keySet()) {
                if (byCode.containsKey(wanted)) found.put(wanted, byCode.get(wanted));
                else problems.add(new Problem(id, college.name(), wanted, "Subject " + wanted + " is not taught here in this semester."));
            }
            if (found.isEmpty()) continue;
            Taught first = year.get(0);
            try {
                exams.checkCycle(tenantId, id, first.sessionId(), null, request.name(), request.startDate(), request.endDate());
            } catch (BusinessRuleViolationException refused) {
                problems.add(new Problem(id, college.name(), null, refused.getMessage()));
                continue;
            }
            matches.add(new Match(college, first.sessionId(), first.sessionLabel(), first.semesterId(), found));
        }
        return new Plan(matches, problems);
    }

    private static Map<String, PaperRequest> checkRequest(ExamRequest request) {
        ExamSetupAccess.name(request.name(), 1, 120, "Enter a name of 1 to 120 characters.", "name");
        if (request.startDate() == null) throw refuse("Choose the start date.", "startDate");
        if (request.endDate() == null) throw refuse("Choose the end date.", "endDate");
        if (request.endDate().isBefore(request.startDate())) throw refuse("The end date must be the same day as, or after, the start date.", "endDate");
        if (request.programCode() == null || request.programCode().isBlank() || request.semesterNumber() == null) throw refuse("Choose the programme and semester.", "programCode");
        if (request.institutionIds() == null || request.institutionIds().isEmpty() || request.institutionIds().stream().anyMatch(java.util.Objects::isNull)) throw refuse("Choose at least one college.", "institutionIds");
        if (request.papers() == null || request.papers().isEmpty() || request.papers().size() > MOST_PAPERS) throw refuse("Add between 1 and " + MOST_PAPERS + " papers.", "papers");
        Map<String, PaperRequest> papers = new LinkedHashMap<>();
        for (PaperRequest paper : request.papers()) {
            if (paper == null || paper.subjectCode() == null || paper.subjectCode().isBlank()) throw refuse("Choose the subject of every paper.", "papers");
            String code = code(paper.subjectCode());
            if (papers.putIfAbsent(code, paper) != null) throw refuse("Subject " + code + " is listed twice.", "papers");
            try {
                ExaminationService.checkPaper(paper.examDate(), paper.startTime(), paper.endTime(), paper.maxMarks(), paper.passMarks());
            } catch (BusinessRuleViolationException wrong) {
                throw new BusinessRuleViolationException(wrong.getErrorCode(), code + ": " + wrong.getMessage(), "papers");
            }
            if (paper.examDate().isBefore(request.startDate()) || paper.examDate().isAfter(request.endDate())) {
                throw refuse(code + ": the exam date must be inside the dates of the exam.", "papers");
            }
        }
        return papers;
    }

    private static BusinessRuleViolationException refuse(String message, String field) {
        return new BusinessRuleViolationException("VALIDATION_FAILED", message, field);
    }

    private static String code(String value) { return value.trim().toUpperCase(Locale.ROOT); }

    private static String words(List<Problem> problems) {
        String first = problems.stream().limit(5).map(p -> p.institutionName() + ": " + p.reason()).collect(Collectors.joining(" "));
        return problems.size() > 5 ? first + " And " + (problems.size() - 5) + " more." : first;
    }

    private static Map<String, Object> answer(Plan plan) {
        return Map.of("matched", plan.matches().stream().map(m -> Map.of("institutionId", m.college().id(), "institutionName", m.college().name(),
                        "academicSessionName", m.sessionLabel(), "subjects", m.papers().entrySet().stream()
                                .map(e -> Map.of("subjectCode", e.getKey(), "subjectName", e.getValue().subjectName())).toList())).toList(),
                "notMatched", plan.problems());
    }
}
