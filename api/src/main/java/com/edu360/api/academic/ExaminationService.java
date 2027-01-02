package com.edu360.api.academic;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.time.Instant;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExaminationService {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;

    public ExaminationService(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    @Transactional
    public Map<String, Object> createCycle(UUID tenantId, TenantPrincipal actor, ExamCycleRequest request) {
        authorize(tenantId, actor, "EXAM_SCHEDULE_INTERNAL", request.institutionId());
        if ("UNIVERSITY".equals(request.cycleType())) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_TYPE_INVALID", "University exams are planned by the Controller of Examinations.", "cycleType");
        }
        checkCycle(tenantId, request.institutionId(), request.academicSessionId(), null,
                request.name(), request.startDate(), request.endDate());
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.exam_cycle
                (tenant_id, exam_cycle_id, institution_id, academic_session_id, semester_id,
                 cycle_name, cycle_type, start_date, end_date, status, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?)
                """, tenantId, id, request.institutionId(), request.academicSessionId(), request.semesterId(),
                request.name().trim(), request.cycleType(), request.startDate(), request.endDate(),
                actor.userAccountId(), actor.userAccountId());
        return jdbc.queryForMap("SELECT * FROM app.exam_cycle WHERE tenant_id = ? AND exam_cycle_id = ?", tenantId, id);
    }

    private com.edu360.api.time.TenantClock tenantClock;

    private com.edu360.api.audit.AuditLogService auditLog;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setAuditLogService(com.edu360.api.audit.AuditLogService auditLog) { this.auditLog = auditLog; }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTenantClock(com.edu360.api.time.TenantClock clock) { this.tenantClock = clock; }

    private LocalDate today(UUID tenantId) {
        return tenantClock != null ? tenantClock.today(tenantId)
                : LocalDate.now(com.edu360.api.time.TenantClock.DEFAULT_ZONE);
    }

    /**
     * EX-01 / EX-02: an exam cycle must sit inside its academic year, and a school cannot have two cycles with the
     * same name in one year. {@code cycleId} is the cycle being edited, or null for a new one.
     */
    public void checkCycle(UUID tenantId, UUID institutionId, UUID sessionId, UUID cycleId, String name,
            LocalDate start, LocalDate end) {
        if (name == null || name.isBlank()) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_NAME_REQUIRED", "Enter a name for this exam cycle.", "name");
        }
        if (name.trim().length() > 120) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_NAME_TOO_LONG", "Use 120 characters or fewer for the name.", "name");
        }
        if (start == null) throw new BusinessRuleViolationException("EXAM_CYCLE_DATES_REQUIRED", "Choose the start date.", "startDate");
        if (end == null) throw new BusinessRuleViolationException("EXAM_CYCLE_DATES_REQUIRED", "Choose the end date.", "endDate");
        if (end.isBefore(start)) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_DATES_INVALID",
                    "The end date must be the same day as, or after, the start date.", "endDate");
        }
        // Taking the academic year's row lock makes two quick clicks wait for each other, so the second one sees
        // the first cycle in the duplicate check below.
        List<Map<String, Object>> sessions = jdbc.queryForList("""
                SELECT session_label, start_date, end_date FROM app.academic_session
                 WHERE tenant_id = ? AND academic_session_id = ? AND (institution_id IS NULL OR institution_id = ?)
                   FOR UPDATE
                """, tenantId, sessionId, institutionId);
        if (sessions.isEmpty()) {
            throw new BusinessRuleViolationException("EXAM_SESSION_NOT_FOUND",
                    "Choose an academic year that belongs to this institution.", "academicSessionId");
        }
        LocalDate from = date(sessions.get(0).get("start_date"));
        LocalDate to = date(sessions.get(0).get("end_date"));
        if ((from != null && start.isBefore(from)) || (to != null && end.isAfter(to))) {
            boolean startWrong = (from != null && start.isBefore(from)) || (to != null && start.isAfter(to));
            throw new BusinessRuleViolationException("EXAM_CYCLE_OUTSIDE_SESSION",
                    "The dates must be inside the academic year " + sessions.get(0).get("session_label") + ", which runs from "
                            + words(from) + " to " + words(to) + ".", startWrong ? "startDate" : "endDate");
        }
        Integer same = jdbc.queryForObject("""
                SELECT count(*) FROM app.exam_cycle
                 WHERE tenant_id = ? AND institution_id = ? AND academic_session_id = ? AND status <> 'CANCELLED'
                   AND lower(btrim(cycle_name)) = lower(btrim(?)) AND (?::uuid IS NULL OR exam_cycle_id <> ?::uuid)
                """, Integer.class, tenantId, institutionId, sessionId, name, cycleId, cycleId);
        if (same != null && same > 0) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_DUPLICATE",
                    "An exam cycle with this name already exists in this academic year. Open that one, or use a different name.", "name");
        }
    }

    /** One exam cycle, locked for the change that follows. Only a draft may be edited or deleted (EX-03). */
    private Map<String, Object> draftCycle(UUID tenantId, TenantPrincipal actor, UUID cycleId, Integer expectedVersion) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT institution_id, academic_session_id, status, row_version, start_date, end_date, schedule_owner
                  FROM app.exam_cycle WHERE tenant_id = ? AND exam_cycle_id = ? FOR UPDATE
                """, tenantId, cycleId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Exam cycle not found.");
        Map<String, Object> cycle = rows.get(0);
        authorizeChange(tenantId, actor, cycle);
        requireEditable(tenantId, String.valueOf(cycle.get("status")), "CONTROLLER".equals(cycle.get("schedule_owner")));
        requireVersion(cycle, expectedVersion);
        return cycle;
    }

    /** A university exam is changed only by the Controller of Examinations; every other cycle by the college or school. */
    private void authorizeChange(UUID tenantId, TenantPrincipal actor, Map<String, Object> cycle) {
        UUID institutionId = (UUID) cycle.get("institution_id");
        if (!"CONTROLLER".equals(cycle.get("schedule_owner"))) {
            authorize(tenantId, actor, "EXAM_SCHEDULE_INTERNAL", institutionId);
        } else if (!holds(tenantId, actor, UniversityExamService.ACTION, institutionId)) {
            throw new UnauthorizedException("This is a university exam. Only the Controller of Examinations can change or delete it.");
        }
    }

    private static void requireVersion(Map<String, Object> row, Integer expectedVersion) {
        if (expectedVersion != null && ((Number) row.get("row_version")).intValue() != expectedVersion) {
            throw new BusinessRuleViolationException("VERSION_CONFLICT",
                    "Someone else changed this while you had it open. Reload the page and try again.");
        }
    }

    /** EX-05: says why the timetable is locked, instead of "not found". */
    private void requireEditable(UUID tenantId, String status, boolean university) {
        // Once approved or published, families have the dates, so not even a paper may be added.
        if ("DRAFT".equals(status)) return;
        throw new BusinessRuleViolationException("EXAM_CYCLE_LOCKED", switch (status) {
            case "PENDING_APPROVAL" -> "This timetable is waiting for approval, so it is locked. "
                    + "To change it, cancel the request in Approvals or ask the approver to send it back.";
            case "SCHEDULED" -> university
                    ? "This university exam is published and families can see its dates, so it cannot be changed or deleted."
                    : standaloneSchool(tenantId) || standaloneCollege(tenantId)
                            ? "This timetable is already approved, so it cannot be changed or deleted."
                            : "This timetable is published and families can see its dates, so it cannot be changed or deleted.";
            default -> "This exam cycle is closed, so its timetable cannot be changed.";
        });
    }

    @Transactional
    public Map<String, Object> updateCycle(UUID tenantId, TenantPrincipal actor, UUID cycleId, ExamCycleUpdateRequest request) {
        Map<String, Object> cycle = draftCycle(tenantId, actor, cycleId, request.rowVersion());
        checkCycle(tenantId, (UUID) cycle.get("institution_id"), (UUID) cycle.get("academic_session_id"), cycleId,
                request.name(), request.startDate(), request.endDate());
        boolean university = "CONTROLLER".equals(cycle.get("schedule_owner"));
        if (!university && (request.cycleType() == null || !List.of("INTERNAL", "MID_TERM", "FINAL_SEMESTER").contains(request.cycleType()))) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_TYPE_INVALID", "Choose the type of exam.", "cycleType");
        }
        Integer outside = jdbc.queryForObject("""
                SELECT count(*) FROM app.exam_schedule
                 WHERE tenant_id = ? AND exam_cycle_id = ? AND (exam_date < ? OR exam_date > ?)
                """, Integer.class, tenantId, cycleId, request.startDate(), request.endDate());
        if (outside != null && outside > 0) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_PAPERS_OUTSIDE",
                    outside + (outside == 1 ? " paper is" : " papers are")
                            + " outside these dates. Change or remove those papers first.", "startDate");
        }
        jdbc.update("""
                UPDATE app.exam_cycle SET cycle_name = ?, cycle_type = ?, start_date = ?, end_date = ?,
                       updated_at = now(), updated_by = ?, row_version = row_version + 1
                 WHERE tenant_id = ? AND exam_cycle_id = ?
                """, request.name().trim(), university ? "UNIVERSITY" : request.cycleType(), request.startDate(), request.endDate(),
                actor.userAccountId(), tenantId, cycleId);
        return jdbc.queryForMap("SELECT * FROM app.exam_cycle WHERE tenant_id = ? AND exam_cycle_id = ?", tenantId, cycleId);
    }

    /** Deletes a draft cycle with its papers and invigilators. Refused once anything real hangs on it. */
    @Transactional
    public void deleteCycle(UUID tenantId, TenantPrincipal actor, UUID cycleId, Integer expectedVersion) {
        draftCycle(tenantId, actor, cycleId, expectedVersion);
        Integer used = jdbc.queryForObject("""
                SELECT (SELECT count(*) FROM app.exam_mark m JOIN app.exam_schedule es ON es.tenant_id = m.tenant_id
                           AND es.exam_schedule_id = m.exam_schedule_id
                         WHERE es.tenant_id = ? AND es.exam_cycle_id = ?)
                     + (SELECT count(*) FROM app.exam_paper_submission ps JOIN app.exam_schedule es ON es.tenant_id = ps.tenant_id
                           AND es.exam_schedule_id = ps.exam_schedule_id
                         WHERE es.tenant_id = ? AND es.exam_cycle_id = ?)
                     + (SELECT count(*) FROM app.hall_ticket h WHERE h.tenant_id = ? AND h.exam_cycle_id = ?)
                     + (SELECT count(*) FROM app.result_publication rp WHERE rp.tenant_id = ? AND rp.exam_cycle_id = ?)
                """, Integer.class, tenantId, cycleId, tenantId, cycleId, tenantId, cycleId, tenantId, cycleId);
        if (used != null && used > 0) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_IN_USE",
                    "This exam cycle already has marks, hall tickets or results, so it cannot be deleted.");
        }
        jdbc.update("""
                DELETE FROM app.exam_invigilator WHERE tenant_id = ? AND exam_schedule_id IN
                       (SELECT exam_schedule_id FROM app.exam_schedule WHERE tenant_id = ? AND exam_cycle_id = ?)
                """, tenantId, tenantId, cycleId);
        jdbc.update("DELETE FROM app.exam_schedule WHERE tenant_id = ? AND exam_cycle_id = ?", tenantId, cycleId);
        jdbc.update("DELETE FROM app.exam_cycle WHERE tenant_id = ? AND exam_cycle_id = ?", tenantId, cycleId);
    }

    /** EX-06: the same rules the database enforces, said on the field that is wrong. */
    static void checkPaper(LocalDate examDate, java.time.LocalTime start, java.time.LocalTime end,
            BigDecimal max, BigDecimal pass) {
        if (examDate == null) throw new BusinessRuleViolationException("EXAM_DATE_REQUIRED", "Choose the exam date.", "examDate");
        if (start == null) throw new BusinessRuleViolationException("EXAM_TIME_REQUIRED", "Choose the start time.", "startTime");
        if (end == null) throw new BusinessRuleViolationException("EXAM_TIME_REQUIRED", "Choose the end time.", "endTime");
        if (!end.isAfter(start)) {
            throw new BusinessRuleViolationException("EXAM_TIME_INVALID", "The end time must be after the start time.", "endTime");
        }
        if (max == null || max.signum() <= 0) {
            throw new BusinessRuleViolationException("EXAM_MAX_MARKS_INVALID", "Maximum marks must be more than 0.", "maxMarks");
        }
        if (pass == null || pass.signum() < 0) {
            throw new BusinessRuleViolationException("EXAM_PASS_MARKS_INVALID", "Pass marks must be 0 or more.", "passMarks");
        }
        if (pass.compareTo(max) > 0) {
            throw new BusinessRuleViolationException("EXAM_PASS_MARKS_INVALID",
                    "Pass marks cannot be more than the maximum marks.", "passMarks");
        }
        requireTwoDecimals(max, "maxMarks");
        requireTwoDecimals(pass, "passMarks");
    }

    /** EX-16: marks are kept to two decimals. Refuse more, rather than rounding without telling anyone. */
    private static void requireTwoDecimals(BigDecimal value, String field) {
        if (value != null && value.stripTrailingZeros().scale() > 2) {
            throw new BusinessRuleViolationException("MARKS_TOO_MANY_DECIMALS",
                    "Use at most two decimal places, for example 37.55.", field);
        }
    }

    private void checkClassClash(UUID tenantId, UUID offeringId, UUID scheduleId, LocalDate examDate,
            java.time.LocalTime start, java.time.LocalTime end) {
        // CI-019: two papers for the same class must not clash in time on the same day. (Two time ranges
        // overlap when each starts before the other ends.) College/semester papers carry no class_id, so
        // this guard applies only to school classes and never blocks a semester exam by mistake.
        Integer clash = jdbc.queryForObject("""
                SELECT count(*)
                  FROM app.exam_schedule es
                  JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                  JOIN app.course_offering target ON target.tenant_id = es.tenant_id AND target.course_offering_id = ?
                 WHERE es.tenant_id = ? AND es.exam_date = ?
                   AND co.class_id IS NOT NULL AND co.class_id = target.class_id
                   AND es.start_time < ? AND es.end_time > ?
                   AND (?::uuid IS NULL OR es.exam_schedule_id <> ?::uuid)
                """, Integer.class, offeringId, tenantId, examDate, end, start, scheduleId, scheduleId);
        if (clash != null && clash > 0) {
            throw new BusinessRuleViolationException("EXAM_SCHEDULE_OVERLAP",
                    "This class already has an exam at an overlapping time on that day. Choose a different time or day.");
        }
    }

    /** A paper of a draft timetable, checked and ready to change. */
    private Map<String, Object> draftPaper(UUID tenantId, TenantPrincipal actor, UUID scheduleId, Integer expectedVersion) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT exam_cycle_id, course_offering_id, row_version, exam_pattern_id FROM app.exam_schedule
                 WHERE tenant_id = ? AND exam_schedule_id = ?
                """, tenantId, scheduleId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Exam paper not found.");
        Map<String, Object> cycle = draftCycle(tenantId, actor, (UUID) rows.get(0).get("exam_cycle_id"), null);
        requireVersion(rows.get(0), expectedVersion);
        Integer used = jdbc.queryForObject("""
                SELECT (SELECT count(*) FROM app.exam_mark WHERE tenant_id = ? AND exam_schedule_id = ?)
                     + (SELECT count(*) FROM app.exam_paper_submission WHERE tenant_id = ? AND exam_schedule_id = ?)
                """, Integer.class, tenantId, scheduleId, tenantId, scheduleId);
        if (used != null && used > 0) {
            throw new BusinessRuleViolationException("EXAM_PAPER_HAS_MARKS",
                    "Marks have already been entered for this paper, so it cannot be changed or removed.");
        }
        Map<String, Object> paper = new java.util.HashMap<>(rows.get(0));
        paper.put("institution_id", cycle.get("institution_id"));
        return paper;
    }

    @Transactional
    public Map<String, Object> updateSchedule(UUID tenantId, TenantPrincipal actor, UUID scheduleId, ExamScheduleUpdateRequest request) {
        Map<String, Object> paper = draftPaper(tenantId, actor, scheduleId, request.rowVersion());
        ExamPatternService.Totals totals = totals(tenantId, (UUID) paper.get("institution_id"), request.examPatternId(),
                (UUID) paper.get("exam_pattern_id"), request.maxMarks(), request.passMarks());
        checkPaper(request.examDate(), request.startTime(), request.endTime(), totals.maxMarks(), totals.passMarks());
        checkClassClash(tenantId, (UUID) paper.get("course_offering_id"), scheduleId,
                request.examDate(), request.startTime(), request.endTime());
        // The database checks invigilator clashes only when an invigilator is added, so a moved paper is checked here.
        Integer busy = jdbc.queryForObject("""
                SELECT count(*) FROM app.exam_invigilator mine
                  JOIN app.exam_invigilator other ON other.tenant_id = mine.tenant_id AND other.staff_user_id = mine.staff_user_id
                   AND other.exam_schedule_id <> mine.exam_schedule_id
                  JOIN app.exam_schedule os ON os.tenant_id = other.tenant_id AND os.exam_schedule_id = other.exam_schedule_id
                 WHERE mine.tenant_id = ? AND mine.exam_schedule_id = ? AND os.exam_date = ?
                   AND os.start_time < ? AND os.end_time > ?
                """, Integer.class, tenantId, scheduleId, request.examDate(), request.endTime(), request.startTime());
        if (busy != null && busy > 0) {
            throw new BusinessRuleViolationException("INVIGILATOR_DOUBLE_BOOKED",
                    "An invigilator of this paper is already busy with another paper at that time. Remove that invigilator first, or choose a different time.");
        }
        jdbc.update("""
                UPDATE app.exam_schedule SET exam_date = ?, start_time = ?, end_time = ?, max_marks = ?, pass_marks = ?,
                       room_id = ?, exam_pattern_id = ?, updated_at = now(), updated_by = ?, row_version = row_version + 1
                 WHERE tenant_id = ? AND exam_schedule_id = ?
                """, request.examDate(), request.startTime(), request.endTime(), totals.maxMarks(), totals.passMarks(),
                request.roomId(), request.examPatternId(), actor.userAccountId(), tenantId, scheduleId);
        return jdbc.queryForMap("SELECT * FROM app.exam_schedule WHERE tenant_id = ? AND exam_schedule_id = ?", tenantId, scheduleId);
    }

    private ExamPatternService patterns;

    /** Exam patterns are optional on a paper, and this keeps the constructor unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setExamPatterns(ExamPatternService patterns) { this.patterns = patterns; }

    /** With a pattern, the maximum and pass marks are the sums of its parts. Without one, they are what was typed. */
    private ExamPatternService.Totals totals(UUID tenantId, UUID institutionId, UUID patternId, UUID currentPatternId,
            BigDecimal max, BigDecimal pass) {
        return patternId == null ? new ExamPatternService.Totals(max, pass)
                : patterns.forPaper(tenantId, institutionId, patternId, currentPatternId);
    }

    @Transactional
    public void deleteSchedule(UUID tenantId, TenantPrincipal actor, UUID scheduleId, Integer expectedVersion) {
        draftPaper(tenantId, actor, scheduleId, expectedVersion);
        jdbc.update("DELETE FROM app.exam_invigilator WHERE tenant_id = ? AND exam_schedule_id = ?", tenantId, scheduleId);
        jdbc.update("DELETE FROM app.exam_schedule WHERE tenant_id = ? AND exam_schedule_id = ?", tenantId, scheduleId);
    }

    /** EX-04: takes an invigilator off a paper. Allowed after approval too, because a teacher may fall ill. */
    @Transactional
    public void removeInvigilator(UUID tenantId, TenantPrincipal actor, UUID scheduleId, UUID staffUserId) {
        authorize(tenantId, actor, "EXAM_SCHEDULE_INTERNAL", institutionForSchedule(tenantId, scheduleId));
        jdbc.update("DELETE FROM app.exam_invigilator WHERE tenant_id = ? AND exam_schedule_id = ? AND staff_user_id = ?",
                tenantId, scheduleId, staffUserId);
    }

    static LocalDate date(Object value) {
        if (value instanceof LocalDate d) return d;
        return value instanceof java.sql.Date d ? d.toLocalDate() : null;
    }

    static String words(LocalDate date) {
        return date == null ? "an open date"
                : date.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH));
    }

    @Transactional
    public Map<String, Object> schedule(UUID tenantId, TenantPrincipal actor, ExamScheduleRequest request) {
        List<Map<String, Object>> cycles = jdbc.queryForList(
                "SELECT institution_id, status, schedule_owner FROM app.exam_cycle WHERE tenant_id = ? AND exam_cycle_id = ? FOR UPDATE",
                tenantId, request.examCycleId());
        if (cycles.isEmpty()) throw new ResourceNotFoundException("Exam cycle not found.");
        authorizeChange(tenantId, actor, cycles.get(0));
        String status = String.valueOf(cycles.get(0).get("status"));
        // TPA-25: a paper added after approval would skip the approver. Without an approval step nothing is skipped.
        boolean approvalRequired = standaloneSchool(tenantId) || standaloneCollege(tenantId);
        if ("SCHEDULED".equals(status) && approvalRequired) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_LOCKED",
                    "This timetable is already approved, so no paper can be added. "
                            + "Create a new exam cycle for the paper and send it for approval.");
        }
        requireEditable(tenantId, status, "CONTROLLER".equals(cycles.get(0).get("schedule_owner")));
        ExamPatternService.Totals totals = totals(tenantId, (UUID) cycles.get(0).get("institution_id"), request.examPatternId(),
                null, request.maxMarks(), request.passMarks());
        checkPaper(request.examDate(), request.startTime(), request.endTime(), totals.maxMarks(), totals.passMarks());
        Integer added = jdbc.queryForObject("""
                SELECT count(*) FROM app.exam_schedule WHERE tenant_id = ? AND exam_cycle_id = ? AND course_offering_id = ?
                """, Integer.class, tenantId, request.examCycleId(), request.courseOfferingId());
        if (added != null && added > 0) {
            throw new BusinessRuleViolationException("EXAM_PAPER_DUPLICATE",
                    "This subject already has a paper in this exam cycle.", "courseOfferingId");
        }
        checkClassClash(tenantId, request.courseOfferingId(), null, request.examDate(), request.startTime(), request.endTime());
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.exam_schedule
                (tenant_id, exam_schedule_id, exam_cycle_id, course_offering_id, exam_date,
                 start_time, end_time, max_marks, pass_marks, room_id, exam_pattern_id, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, tenantId, id, request.examCycleId(), request.courseOfferingId(), request.examDate(),
                request.startTime(), request.endTime(), totals.maxMarks(), totals.passMarks(),
                request.roomId(), request.examPatternId(), actor.userAccountId(), actor.userAccountId());
        return jdbc.queryForMap("SELECT * FROM app.exam_schedule WHERE tenant_id = ? AND exam_schedule_id = ?", tenantId, id);
    }

    private com.edu360.api.approval.StandaloneSchoolApprovals standaloneApprovals;

    /** Standalone-school approval chain (decision TPA-16). Optional so existing construction is unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setStandaloneSchoolApprovals(com.edu360.api.approval.StandaloneSchoolApprovals approvals) {
        this.standaloneApprovals = approvals;
    }

    private com.edu360.api.approval.StandaloneCollegeApprovals collegeApprovals;

    /** Standalone-college approval ladder (decision TPA-16). Optional so existing construction is unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setStandaloneCollegeApprovals(com.edu360.api.approval.StandaloneCollegeApprovals approvals) {
        this.collegeApprovals = approvals;
    }

    private boolean standaloneSchool(UUID tenantId) {
        return standaloneApprovals != null && standaloneApprovals.isStandaloneSchool(tenantId);
    }

    private boolean standaloneCollege(UUID tenantId) {
        return collegeApprovals != null && collegeApprovals.isStandaloneCollege(tenantId);
    }

    /**
     * A standalone school or standalone college sends a draft exam timetable for approval. School: the Vice
     * Principal, or the Principal when there is no Vice Principal (Management when the Principal asks). Standalone
     * college: the Vice Principal (College), else the Principal (College), else Management, else the Governing Body
     * Approver. Every other tenant type keeps refusing (EXAM_APPROVAL_NOT_REQUIRED). The cycle is locked while it waits and
     * becomes SCHEDULED only when approved; a rejection returns it to DRAFT with the reason sent to the requester.
     */
    @Transactional
    public Map<String, Object> submitForApproval(UUID tenantId, TenantPrincipal actor, UUID cycleId) {
        Map<String, Object> cycle = jdbc.query("""
                SELECT institution_id, status, cycle_name FROM app.exam_cycle WHERE tenant_id = ? AND exam_cycle_id = ?
                """, rs -> rs.next() ? Map.<String, Object>of("institutionId", rs.getObject(1, UUID.class),
                        "status", rs.getString(2), "name", rs.getString(3)) : null, tenantId, cycleId);
        if (cycle == null) throw new ResourceNotFoundException("Exam cycle not found.");
        UUID institutionId = (UUID) cycle.get("institutionId");
        authorize(tenantId, actor, "EXAM_SCHEDULE_INTERNAL", institutionId);
        boolean school = standaloneSchool(tenantId);
        if (!school && !standaloneCollege(tenantId)) {
            throw new BusinessRuleViolationException("EXAM_APPROVAL_NOT_REQUIRED",
                    "This institution does not send exam timetables for approval.");
        }
        if (!"DRAFT".equals(cycle.get("status"))) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_NOT_DRAFT",
                    "Only a draft exam timetable can be sent for approval. Refresh to see its current status.");
        }
        Integer papers = jdbc.queryForObject(
                "SELECT count(*) FROM app.exam_schedule WHERE tenant_id = ? AND exam_cycle_id = ?",
                Integer.class, tenantId, cycleId);
        if (papers == null || papers == 0) {
            throw new BusinessRuleViolationException("EXAM_TIMETABLE_EMPTY",
                    "Add at least one exam paper before sending the timetable for approval.");
        }
        String role = com.edu360.api.tenant.TenantContext.currentActiveRoleCode();
        if (role == null || role.isBlank()) {
            throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED",
                    "Select your active role before sending the timetable for approval.");
        }
        java.util.List<String> roles = school
                ? standaloneApprovals.stepRoles(tenantId, institutionId,
                        com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind.RECORDS, role)
                : collegeApprovals.examTimetableStepRoles(tenantId, institutionId, role);
        UUID approvalId = UUID.randomUUID();
        java.time.OffsetDateTime now = com.edu360.api.time.SqlTime.nowUtc();
        jdbc.update("""
                INSERT INTO app.approval_request
                  (tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,
                   requested_by_user_id,requester_active_role,status,current_step_no,created_at,created_by,
                   updated_at,updated_by,row_version)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,1)
                """, tenantId, approvalId, institutionId, "EXAM_TIMETABLE", "EXAM_CYCLE", cycleId,
                actor.userAccountId(), role, "PENDING", 1, now, actor.userAccountId(), now, actor.userAccountId());
        jdbc.update("""
                UPDATE app.exam_cycle SET status='PENDING_APPROVAL', approval_request_id=?, updated_by=?
                 WHERE tenant_id=? AND exam_cycle_id=? AND status='DRAFT'
                """, approvalId, actor.userAccountId(), tenantId, cycleId);
        if (school) {
            standaloneApprovals.insertSteps(tenantId, approvalId, roles, actor.userAccountId(), now);
        } else {
            collegeApprovals.insertSteps(tenantId, approvalId, roles, actor.userAccountId(), now);
        }
        return Map.of("examCycleId", cycleId, "status", "PENDING_APPROVAL", "approvalRequestId", approvalId,
                "message", "The exam timetable was sent for approval to "
                        + com.edu360.api.approval.StandaloneSchoolApprovals.chainWords(roles)
                        + ". It is locked until they decide.");
    }

    /**
     * NB-18: where exam timetables are not sent for approval, publishing shows the dates to students and parents.
     * Standalone schools and colleges keep their approval (UD-46). A published cycle cannot be changed or deleted.
     */
    @Transactional
    public Map<String, Object> publishCycle(UUID tenantId, TenantPrincipal actor, UUID cycleId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT institution_id, status, schedule_owner FROM app.exam_cycle WHERE tenant_id = ? AND exam_cycle_id = ? FOR UPDATE
                """, tenantId, cycleId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Exam cycle not found.");
        UUID institutionId = (UUID) rows.get(0).get("institution_id");
        authorize(tenantId, actor, "EXAM_SCHEDULE_INTERNAL", institutionId);
        if (standaloneSchool(tenantId) || standaloneCollege(tenantId)) {
            throw new BusinessRuleViolationException("EXAM_PUBLISH_NEEDS_APPROVAL",
                    "Your institution sends exam timetables for approval. Use Send for approval instead.");
        }
        // UD-58: the Examination Clerk prepares the timetable, but only the Admin shows it to families.
        String role = com.edu360.api.tenant.TenantContext.currentActiveRoleCode();
        if (role == null || role.isBlank()) {
            throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED", "Select your active role before publishing the timetable.");
        }
        if (!(isSchoolInstitution(tenantId, institutionId) ? "SCHOOL_ADMIN" : "COLLEGE_ADMIN").equalsIgnoreCase(role)) {
            throw new BusinessRuleViolationException("WRONG_PUBLISHER_FOR_MODE",
                    "The College Admin or School Admin publishes the exam timetable.");
        }
        if ("CONTROLLER".equals(rows.get(0).get("schedule_owner"))) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_IS_UNIVERSITY",
                    "This is a university exam. The Controller of Examinations publishes it.");
        }
        String status = String.valueOf(rows.get(0).get("status"));
        if ("SCHEDULED".equals(status)) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_ALREADY_PUBLISHED", "This exam timetable is already published.");
        }
        if (!"DRAFT".equals(status)) {
            throw new BusinessRuleViolationException("EXAM_CYCLE_NOT_DRAFT",
                    "Only a draft exam timetable can be published. Refresh to see its current status.");
        }
        Integer papers = jdbc.queryForObject("SELECT count(*) FROM app.exam_schedule WHERE tenant_id = ? AND exam_cycle_id = ?",
                Integer.class, tenantId, cycleId);
        if (papers == null || papers == 0) {
            throw new BusinessRuleViolationException("EXAM_TIMETABLE_EMPTY", "Add at least one exam paper before publishing the timetable.");
        }
        jdbc.update("""
                UPDATE app.exam_cycle SET status='SCHEDULED', updated_at=now(), updated_by=?, row_version=row_version+1
                 WHERE tenant_id=? AND exam_cycle_id=? AND status='DRAFT'
                """, actor.userAccountId(), tenantId, cycleId);
        if (auditLog != null) {
            auditLog.record(new com.edu360.api.audit.AuditEntry(com.edu360.api.audit.AuditEventType.EDIT, "EXAM_SCHEDULE_INTERNAL", "EXAM_CYCLE",
                    cycleId, institutionId, Map.of("status", "DRAFT"), Map.of("status", "SCHEDULED", "papers", papers), 1, "N", "SUCCESS"));
        }
        return Map.of("examCycleId", cycleId, "status", "SCHEDULED");
    }

    @Transactional
    public void assignInvigilator(UUID tenantId, TenantPrincipal actor, UUID scheduleId, UUID staffUserId) {
        UUID institutionId = institutionForSchedule(tenantId, scheduleId);
        authorize(tenantId, actor, "EXAM_SCHEDULE_INTERNAL", institutionId);
        UUID invigilatorAccount = resolveInvigilatorAccount(tenantId, institutionId, staffUserId);
        Integer already = jdbc.queryForObject(
                "SELECT count(*) FROM app.exam_invigilator WHERE tenant_id=? AND exam_schedule_id=? AND staff_user_id=?",
                Integer.class, tenantId, scheduleId, invigilatorAccount);
        if (already != null && already > 0) {
            throw new BusinessRuleViolationException("INVIGILATOR_ALREADY_ASSIGNED",
                    "This teacher is already an invigilator for this paper.");
        }
        jdbc.update("""
                INSERT INTO app.exam_invigilator
                (tenant_id, exam_invigilator_id, exam_schedule_id, staff_user_id, assigned_by)
                VALUES (?, ?, ?, ?, ?)
                """, tenantId, UUID.randomUUID(), scheduleId, invigilatorAccount, actor.userAccountId());
    }

    /**
     * The teacher list returns staff PROFILE ids, but exam_invigilator.staff_user_id points at the sign-in account.
     * Accept either id and resolve the account here, so a profile id no longer fails the foreign key (shown to the
     * user as "We couldn't find that record"). The teacher must work at the exam's institution and have an account.
     */
    private UUID resolveInvigilatorAccount(UUID tenantId, UUID institutionId, UUID staffId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT sp.user_account_id, sp.full_name
                  FROM app.staff_profile sp
                 WHERE sp.tenant_id = ? AND (sp.staff_profile_id = ? OR sp.user_account_id = ?)
                   AND EXISTS (SELECT 1 FROM app.staff_assignment sa
                                WHERE sa.tenant_id = sp.tenant_id AND sa.staff_profile_id = sp.staff_profile_id
                                  AND sa.institution_id = ? AND sa.status = 'ACTIVE')
                """, tenantId, staffId, staffId, institutionId);
        if (rows.isEmpty()) {
            throw new BusinessRuleViolationException("INVIGILATOR_NOT_IN_INSTITUTION",
                    "Choose a teacher who works at this school.");
        }
        Object account = rows.get(0).get("user_account_id");
        if (account == null) {
            throw new BusinessRuleViolationException("INVIGILATOR_HAS_NO_ACCOUNT",
                    rows.get(0).get("full_name") + " has no sign-in account yet. Create their account first, then assign them.");
        }
        return (UUID) account;
    }

    @Transactional(readOnly = true)
    public List<Map<String,Object>> cycles(UUID tenantId,TenantPrincipal actor,UUID institutionId) {
        authorizeAny(tenantId,actor,institutionId,"EXAM_SCHEDULE_INTERNAL","HALL_TICKET_GENERATE","HALL_TICKET_OVERRIDE","EXAM_VIEW","MARKS_ENTER");
        // EX-12: a sent-back timetable is a draft again. The reason is shown only to the people who prepare it.
        boolean preparer = holds(tenantId, actor, "EXAM_SCHEDULE_INTERNAL", institutionId);
        List<Map<String,Object>> rows = jdbc.queryForList("""
                SELECT c.exam_cycle_id,c.cycle_name,c.cycle_type,c.start_date,c.end_date,c.status,c.academic_session_id,
                       c.semester_id,c.row_version,c.schedule_owner,c.university_exam_id,
                       (SELECT count(*) FROM app.exam_schedule es WHERE es.tenant_id=c.tenant_id AND es.exam_cycle_id=c.exam_cycle_id) AS paper_count,
                       (SELECT max(es.exam_date) FROM app.exam_schedule es WHERE es.tenant_id=c.tenant_id AND es.exam_cycle_id=c.exam_cycle_id) AS last_exam_date,
                       CASE WHEN back.status='REJECTED' THEN back.remark END AS sent_back_reason,
                       CASE WHEN back.status='REJECTED' THEN back.decided_by END AS sent_back_by,
                       CASE WHEN back.status='REJECTED' THEN back.decided_at END AS sent_back_at
                  FROM app.exam_cycle c
                  LEFT JOIN LATERAL (
                       SELECT ar.status, st.remark, st.decided_at, ua.display_name AS decided_by
                         FROM app.approval_request ar
                         LEFT JOIN app.approval_step st ON st.tenant_id=ar.tenant_id
                          AND st.approval_request_id=ar.approval_request_id AND st.decision='REJECTED'
                         LEFT JOIN app.user_account ua ON ua.tenant_id=st.tenant_id AND ua.user_account_id=st.acted_by_user_id
                        WHERE ?::boolean AND c.status='DRAFT' AND ar.tenant_id=c.tenant_id AND ar.process_code='EXAM_TIMETABLE'
                          AND ar.subject_type='EXAM_CYCLE' AND ar.subject_id=c.exam_cycle_id
                        ORDER BY ar.created_at DESC LIMIT 1) back ON true
                 WHERE c.tenant_id=? AND c.institution_id=?
                 ORDER BY c.start_date DESC,c.cycle_name
                """,preparer,tenantId,institutionId);
        boolean approvalRequired = standaloneSchool(tenantId) || standaloneCollege(tenantId);
        if (approvalRequired) {
            rows = rows.stream().map(r -> { Map<String,Object> m = new java.util.HashMap<>(r); m.put("approval_required", true); return m; })
                    .collect(java.util.stream.Collectors.toList());
        }
        return rows;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> schedules(UUID tenantId, TenantPrincipal actor, UUID cycleId) {
        UUID institutionId = jdbc.query("""
                SELECT institution_id FROM app.exam_cycle WHERE tenant_id = ? AND exam_cycle_id = ?
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, cycleId);
        if (institutionId == null) throw new ResourceNotFoundException("Exam cycle not found.");
        authorizeAny(tenantId, actor, institutionId, "EXAM_SCHEDULE_INTERNAL", "EXAM_VIEW", "MARKS_ENTER");
        // RT-02d: can_enter_marks mirrors assertCanEnterMarksForOffering (MARKS_ENTER, and an exam controller
        // or a teacher allocated to the paper's subject), so the marks page can grey out papers the caller
        // would be refused on. A display hint only: enterMarks still checks on every save.
        boolean marksEnter = holds(tenantId, actor, "MARKS_ENTER", institutionId);
        boolean examController = holds(tenantId, actor, "EXAM_SCHEDULE_INTERNAL", institutionId);
        RbacScope department = departmentScope(new RbacPrincipal(tenantId, actor.userAccountId()), institutionId);
        UUID departmentId = department == null ? null : department.departmentId();
        List<Map<String, Object>> papers = jdbc.queryForList("""
                SELECT es.*, ec.cycle_name, ec.cycle_type, sub.subject_name AS subject_name, sc.class_name AS class_name,
                       rm.room_number, pt.pattern_name || ' v' || pt.version_no AS exam_pattern_name,
                       (SELECT count(*) FROM app.exam_mark em WHERE em.tenant_id = es.tenant_id AND em.exam_schedule_id = es.exam_schedule_id) AS marks_entered,
                       (SELECT count(*) FROM app.exam_mark em WHERE em.tenant_id = es.tenant_id AND em.exam_schedule_id = es.exam_schedule_id
                           AND em.status = 'APPROVED') AS marks_approved,
                       (?::boolean AND (?::boolean OR EXISTS (
                            SELECT 1 FROM app.subject_allocation sa
                              JOIN app.staff_assignment st ON st.tenant_id = sa.tenant_id AND st.staff_assignment_id = sa.staff_assignment_id
                              JOIN app.staff_profile sp ON sp.tenant_id = st.tenant_id AND sp.staff_profile_id = st.staff_profile_id
                             WHERE sa.tenant_id = es.tenant_id AND sa.course_offering_id = es.course_offering_id
                               AND sa.status = 'ACTIVE' AND sp.user_account_id = ?))) AS can_enter_marks
                  FROM app.exam_schedule es JOIN app.exam_cycle ec
                    ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
                  LEFT JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                  LEFT JOIN app.subject sub ON sub.tenant_id = co.tenant_id AND sub.subject_id = co.subject_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id = co.tenant_id AND sc.class_id = co.class_id
                  LEFT JOIN app.room rm ON rm.tenant_id = es.tenant_id AND rm.room_id = es.room_id
                  LEFT JOIN app.exam_pattern pt ON pt.tenant_id = es.tenant_id AND pt.exam_pattern_id = es.exam_pattern_id
                 WHERE es.tenant_id = ? AND es.exam_cycle_id = ?
                   AND (?::uuid IS NULL
                        OR EXISTS (SELECT 1 FROM app.semester sem
                              JOIN app.program_year py ON py.tenant_id = sem.tenant_id AND py.program_year_id = sem.program_year_id
                              JOIN app.program pr ON pr.tenant_id = py.tenant_id AND pr.program_id = py.program_id
                             WHERE sem.tenant_id = co.tenant_id AND sem.semester_id = co.semester_id AND pr.department_id = ?::uuid)
                        OR EXISTS (SELECT 1 FROM app.subject_allocation sa
                              JOIN app.staff_assignment st ON st.tenant_id = sa.tenant_id AND st.staff_assignment_id = sa.staff_assignment_id
                              JOIN app.staff_profile sp ON sp.tenant_id = st.tenant_id AND sp.staff_profile_id = st.staff_profile_id
                             WHERE sa.tenant_id = es.tenant_id AND sa.course_offering_id = es.course_offering_id
                               AND sa.status = 'ACTIVE' AND sp.user_account_id = ?))
                 ORDER BY es.exam_date, es.start_time
                """, marksEnter, examController, actor.userAccountId(), tenantId, cycleId,
                departmentId, departmentId, actor.userAccountId());
        // EX-04: who invigilates each paper. EX-14: whether marks are open yet, by the school's own calendar day.
        Map<Object, List<Map<String, Object>>> invigilators = jdbc.queryForList("""
                SELECT ei.exam_schedule_id, ei.staff_user_id, COALESCE(sp.full_name, ua.display_name) AS full_name,
                       ua.status AS account_status
                  FROM app.exam_invigilator ei
                  JOIN app.exam_schedule es ON es.tenant_id = ei.tenant_id AND es.exam_schedule_id = ei.exam_schedule_id
                  JOIN app.user_account ua ON ua.tenant_id = ei.tenant_id AND ua.user_account_id = ei.staff_user_id
                  LEFT JOIN app.staff_profile sp ON sp.tenant_id = ei.tenant_id AND sp.user_account_id = ei.staff_user_id
                 WHERE ei.tenant_id = ? AND es.exam_cycle_id = ?
                 ORDER BY full_name
                """, tenantId, cycleId).stream()
                .collect(java.util.stream.Collectors.groupingBy(r -> r.get("exam_schedule_id")));
        LocalDate today = today(tenantId);
        return papers.stream().map(paper -> {
            Map<String, Object> row = new java.util.LinkedHashMap<>(paper);
            row.put("invigilators", invigilators.getOrDefault(paper.get("exam_schedule_id"), List.of()));
            LocalDate examDate = date(paper.get("exam_date"));
            row.put("marks_open", examDate == null || !examDate.isAfter(today));
            return row;
        }).collect(java.util.stream.Collectors.toList());
    }

    @Transactional
    public Map<String, Object> enterMarks(UUID tenantId, TenantPrincipal actor, MarksEntryRequest request) {
        Map<String, Object> offering = jdbc.queryForMap("""
                SELECT co.institution_id, co.course_offering_id, co.class_id, co.semester_id, co.academic_session_id,
                       es.exam_date, es.exam_pattern_id
                  FROM app.exam_schedule es
                  JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                 WHERE es.tenant_id = ? AND es.exam_schedule_id = ?
                """, tenantId, request.examScheduleId());
        UUID institutionId = (UUID) offering.get("institution_id");
        boolean ownSectionsOnly = assertCanEnterMarksForOffering(tenantId, actor, institutionId, (UUID) offering.get("course_offering_id"));
        // EX-14 (decided 25 Dec 2026): marks open on the exam day, never before it.
        LocalDate examDate = date(offering.get("exam_date"));
        if (examDate != null && examDate.isAfter(today(tenantId))) {
            throw new BusinessRuleViolationException("MARKS_BEFORE_EXAM_DATE",
                    "This exam is on " + words(examDate) + ". Marks can be entered from that day.");
        }
        // BLK-05: the student must belong to this paper's class (school) or semester (college).
        Integer enrolled = jdbc.queryForObject("""
                SELECT count(*) FROM app.student_enrollment e
                  JOIN app.section s ON s.tenant_id = e.tenant_id AND s.institution_id = e.institution_id AND s.section_id = e.section_id
                 WHERE e.tenant_id = ? AND e.institution_id = ? AND e.student_profile_id = ?
                   AND e.academic_session_id = ? AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL
                   AND ( (?::uuid IS NOT NULL AND s.class_id = ?::uuid) OR (?::uuid IS NOT NULL AND s.semester_id = ?::uuid) )
                """, Integer.class, tenantId, institutionId, request.studentProfileId(),
                offering.get("academic_session_id"), offering.get("class_id"), offering.get("class_id"),
                offering.get("semester_id"), offering.get("semester_id"));
        if (enrolled == null || enrolled == 0) {
            throw new BusinessRuleViolationException("MARKS_STUDENT_NOT_IN_CLASS",
                    "This student is not in the class for this paper, so marks cannot be entered.");
        }
        if (ownSectionsOnly) {
            Integer taught = jdbc.queryForObject("""
                    SELECT count(*) FROM app.student_enrollment e
                     WHERE e.tenant_id = ? AND e.student_profile_id = ? AND e.academic_session_id = ?
                       AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL
                       AND
                    """ + TaughtSections.TEACHES_ENROLMENT, Integer.class, tenantId, request.studentProfileId(),
                    offering.get("academic_session_id"), offering.get("course_offering_id"), actor.userAccountId());
            if (taught == null || taught == 0) {
                throw new BusinessRuleViolationException("MARKS_SECTION_NOT_TAUGHT",
                        "You can only enter marks for students in the sections you teach this subject to.");
            }
        }
        // School marks chain (migration 156): once a section's paper is sent for approval or approved, its marks
        // are frozen; a sent-back paper (REJECTED) opens them again for correction.
        Integer frozen = jdbc.queryForObject("""
                SELECT count(*) FROM app.exam_paper_submission ps
                  JOIN app.student_enrollment e ON e.tenant_id = ps.tenant_id AND e.section_id = ps.section_id
                 WHERE ps.tenant_id = ? AND ps.exam_schedule_id = ? AND e.student_profile_id = ?
                   AND e.academic_session_id = ? AND ps.status IN ('SUBMITTED','APPROVED')
                """, Integer.class, tenantId, request.examScheduleId(), request.studentProfileId(),
                offering.get("academic_session_id"));
        if (frozen != null && frozen > 0) {
            throw new BusinessRuleViolationException("MARKS_SENT_FOR_APPROVAL",
                    "This paper has been sent for approval for this student's section, so its marks cannot be changed now. "
                            + "If the approver sends it back, you can correct it.");
        }
        List<ExamPatternService.Part> parts = parts(tenantId, offering.get("exam_pattern_id"));
        Map<UUID, BigDecimal> partMarks = checkParts(parts, request);
        // The total of a paper with parts is worked out here; a total sent by the browser is not used.
        BigDecimal marks = partMarks.isEmpty() ? request.marksObtained()
                : partMarks.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (request.isAbsent() && marks != null) {
            throw new BusinessRuleViolationException("ABSENT_MARKS_CONFLICT", "An absent student cannot also have a marks value.");
        }
        if (!request.isAbsent() && marks == null) {
            throw new BusinessRuleViolationException("MARKS_REQUIRED", "Marks are required unless the student is absent.");
        }
        requireTwoDecimals(marks, "marksObtained");
        BigDecimal max = jdbc.queryForObject("SELECT max_marks FROM app.exam_schedule WHERE tenant_id = ? AND exam_schedule_id = ?",
                BigDecimal.class, tenantId, request.examScheduleId());
        if (marks != null && (marks.signum() < 0 || marks.compareTo(max) > 0)) {
            throw new BusinessRuleViolationException("INVALID_MARKS", "Marks must be within the exam's maximum marks.");
        }
        String existingStatus = jdbc.query("""
                SELECT status FROM app.exam_mark
                 WHERE tenant_id = ? AND exam_schedule_id = ? AND student_profile_id = ?
                """, rs -> rs.next() ? rs.getString(1) : null, tenantId, request.examScheduleId(), request.studentProfileId());
        if (existingStatus != null && !List.of("ENTERED", "REJECTED").contains(existingStatus)) {
            throw new BusinessRuleViolationException("MARKS_ALREADY_SUBMITTED", "Marks cannot be edited after course-teacher submission or moderation has started.");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.exam_mark
                (tenant_id, exam_mark_id, exam_schedule_id, student_profile_id, marks_obtained, is_absent,
                 course_teacher_user_id, external_examiner_user_id, status, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'ENTERED', ?, ?)
                ON CONFLICT (tenant_id, exam_schedule_id, student_profile_id)
                DO UPDATE SET marks_obtained = EXCLUDED.marks_obtained, is_absent = EXCLUDED.is_absent,
                              status = 'ENTERED', course_teacher_decision = 'PENDING',
                              external_examiner_user_id = EXCLUDED.external_examiner_user_id, external_examiner_decision = 'PENDING', moderated_marks = NULL,
                              updated_at = now(), updated_by = EXCLUDED.updated_by,
                              row_version = app.exam_mark.row_version + 1
                """, tenantId, id, request.examScheduleId(), request.studentProfileId(), marks,
                request.isAbsent(), actor.userAccountId(), request.externalExaminerUserId(),
                actor.userAccountId(), actor.userAccountId());
        Map<String, Object> saved = jdbc.queryForMap("""
                SELECT * FROM app.exam_mark WHERE tenant_id = ? AND exam_schedule_id = ? AND student_profile_id = ?
                """, tenantId, request.examScheduleId(), request.studentProfileId());
        if (!parts.isEmpty()) savePartMarks(tenantId, actor, institutionId, (UUID) saved.get("exam_mark_id"), partMarks);
        return saved;
    }

    private List<ExamPatternService.Part> parts(UUID tenantId, Object patternId) {
        return patternId == null ? List.of() : patterns.parts(tenantId, (UUID) patternId);
    }

    /**
     * The marks of each part, in the pattern's order; empty for an absent student and for a paper without a pattern.
     * Every part is needed, so a total never looks final while a part is missing.
     */
    private static Map<UUID, BigDecimal> checkParts(List<ExamPatternService.Part> parts, MarksEntryRequest request) {
        List<PartMark> sent = request.parts() == null ? List.of() : request.parts();
        if (parts.isEmpty()) {
            if (sent.isEmpty()) return Map.of();
            throw new BusinessRuleViolationException("MARKS_PARTS_NOT_USED", "This paper has no parts. Enter one mark for the whole paper.", "parts");
        }
        if (request.isAbsent()) {
            if (sent.stream().allMatch(p -> p != null && p.marks() == null)) return Map.of();
            throw new BusinessRuleViolationException("ABSENT_MARKS_CONFLICT", "An absent student cannot also have a marks value.");
        }
        Map<UUID, BigDecimal> given = new java.util.HashMap<>();
        for (PartMark part : sent) {
            if (part == null || parts.stream().noneMatch(p -> p.componentId().equals(part.componentId()))) {
                throw new BusinessRuleViolationException("MARKS_PART_UNKNOWN", "One of the parts does not belong to this paper. Reload the page and try again.", "parts");
            }
            if (given.containsKey(part.componentId())) {
                throw new BusinessRuleViolationException("MARKS_PART_TWICE", "The marks of one part were sent twice.", "parts");
            }
            given.put(part.componentId(), part.marks());
        }
        Map<UUID, BigDecimal> marks = new java.util.LinkedHashMap<>();
        for (ExamPatternService.Part part : parts) {
            BigDecimal value = given.get(part.componentId());
            if (value == null) {
                throw new BusinessRuleViolationException("MARKS_PART_REQUIRED", "Enter the marks of every part. \"" + part.name() + "\" is missing.", "parts");
            }
            requireTwoDecimals(value, "parts");
            if (value.signum() < 0 || value.compareTo(part.maxMarks()) > 0) {
                throw new BusinessRuleViolationException("INVALID_MARKS", "Marks for \"" + part.name() + "\" must be from 0 to "
                        + part.maxMarks().stripTrailingZeros().toPlainString() + ".", "parts");
            }
            marks.put(part.componentId(), value);
        }
        return marks;
    }

    private void savePartMarks(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID markId, Map<UUID, BigDecimal> partMarks) {
        if (partMarks.isEmpty()) {
            jdbc.update("DELETE FROM app.exam_mark_component WHERE tenant_id = ? AND exam_mark_id = ?", tenantId, markId);
        }
        partMarks.forEach((componentId, marks) -> jdbc.update("""
                INSERT INTO app.exam_mark_component
                (tenant_id, exam_mark_component_id, institution_id, exam_mark_id, component_id, marks_obtained, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, exam_mark_id, component_id)
                DO UPDATE SET marks_obtained = EXCLUDED.marks_obtained, updated_by = EXCLUDED.updated_by
                """, tenantId, UUID.randomUUID(), institutionId, markId, componentId, marks, actor.userAccountId(), actor.userAccountId()));
    }

    /**
     * BLK-05 guard, shared by enterMarks and the marks sheet: the caller must hold MARKS_ENTER for the
     * institution, and - unless they are an exam controller (EXAM_SCHEDULE_INTERNAL) - be allocated to the
     * paper's subject. A teacher who is not allocated is denied, so they never see another class's roster either.
     */
    /** Returns true when the caller is a teacher, limited to the sections they teach (CT-21); false for an exam controller. */
    private boolean assertCanEnterMarksForOffering(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID courseOfferingId) {
        authorize(tenantId, actor, "MARKS_ENTER", institutionId);
        boolean examController = holds(tenantId, actor, "EXAM_SCHEDULE_INTERNAL", institutionId);
        if (!examController) {
            Integer allocated = jdbc.queryForObject("""
                    SELECT count(*) FROM app.subject_allocation sa
                      JOIN app.staff_assignment st ON st.tenant_id = sa.tenant_id AND st.staff_assignment_id = sa.staff_assignment_id
                      JOIN app.staff_profile sp ON sp.tenant_id = st.tenant_id AND sp.staff_profile_id = st.staff_profile_id
                     WHERE sa.tenant_id = ? AND sa.course_offering_id = ? AND sa.status = 'ACTIVE' AND sp.user_account_id = ?
                    """, Integer.class, tenantId, courseOfferingId, actor.userAccountId());
            if (allocated == null || allocated == 0) {
                throw new BusinessRuleViolationException("MARKS_SUBJECT_NOT_ALLOCATED",
                        "You can only enter marks for a subject you are allocated to teach.");
            }
        }
        return !examController;
    }

    /**
     * UX-28: the whole class roster for one exam paper, each student with their current mark (if any), so the
     * teacher can fill a grid instead of searching one student at a time. Same guard as entering a single mark.
     */
    public Map<String, Object> marksSheet(UUID tenantId, TenantPrincipal actor, UUID examScheduleId) {
        Map<String, Object> offering = jdbc.queryForMap("""
                SELECT co.institution_id, co.course_offering_id, co.class_id, co.semester_id, co.academic_session_id,
                       es.exam_date, es.exam_pattern_id
                  FROM app.exam_schedule es
                  JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                 WHERE es.tenant_id = ? AND es.exam_schedule_id = ?
                """, tenantId, examScheduleId);
        UUID institutionId = (UUID) offering.get("institution_id");
        boolean ownSectionsOnly = assertCanEnterMarksForOffering(tenantId, actor, institutionId, (UUID) offering.get("course_offering_id"));
        BigDecimal max = jdbc.queryForObject("SELECT max_marks FROM app.exam_schedule WHERE tenant_id = ? AND exam_schedule_id = ?",
                BigDecimal.class, tenantId, examScheduleId);
        List<Map<String, Object>> students = jdbc.queryForList("""
                SELECT sp.student_profile_id, sp.full_name AS student_name, sp.student_code,
                       em.marks_obtained, em.is_absent, em.status
                  FROM app.student_enrollment e
                  JOIN app.section s ON s.tenant_id = e.tenant_id AND s.institution_id = e.institution_id AND s.section_id = e.section_id
                  JOIN app.student_profile sp ON sp.tenant_id = e.tenant_id AND sp.institution_id = e.institution_id
                    AND sp.student_profile_id = e.student_profile_id AND sp.status = 'ACTIVE'
                  LEFT JOIN app.exam_mark em ON em.tenant_id = e.tenant_id AND em.exam_schedule_id = ?
                    AND em.student_profile_id = e.student_profile_id
                 WHERE e.tenant_id = ? AND e.institution_id = ? AND e.academic_session_id = ?
                   AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL
                   AND ( (?::uuid IS NOT NULL AND s.class_id = ?::uuid) OR (?::uuid IS NOT NULL AND s.semester_id = ?::uuid) )
                   AND (NOT ?::boolean OR
                """ + TaughtSections.TEACHES_ENROLMENT + """
                   )
                 ORDER BY sp.full_name
                """, examScheduleId, tenantId, institutionId, offering.get("academic_session_id"),
                offering.get("class_id"), offering.get("class_id"), offering.get("semester_id"), offering.get("semester_id"),
                ownSectionsOnly, offering.get("course_offering_id"), actor.userAccountId());
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("maxMarks", max);
        LocalDate examDate = date(offering.get("exam_date"));
        body.put("examDate", examDate);
        body.put("marksOpen", examDate == null || !examDate.isAfter(today(tenantId)));
        List<ExamPatternService.Part> parts = parts(tenantId, offering.get("exam_pattern_id"));
        Map<Object, Map<Object, Object>> partMarks = new java.util.HashMap<>();
        if (!parts.isEmpty()) {
            jdbc.queryForList("""
                    SELECT em.student_profile_id, mc.component_id, mc.marks_obtained
                      FROM app.exam_mark_component mc JOIN app.exam_mark em ON em.tenant_id = mc.tenant_id AND em.exam_mark_id = mc.exam_mark_id
                     WHERE em.tenant_id = ? AND em.exam_schedule_id = ?
                    """, tenantId, examScheduleId).forEach(row -> partMarks
                    .computeIfAbsent(row.get("student_profile_id"), id -> new java.util.HashMap<>())
                    .put(row.get("component_id"), row.get("marks_obtained")));
        }
        body.put("parts", parts);
        body.put("students", students.stream().map(student -> {
            Map<String, Object> row = new java.util.LinkedHashMap<>(student);
            row.put("parts", partMarks.getOrDefault(student.get("student_profile_id"), Map.of()));
            return row;
        }).toList());
        return body;
    }

    @Transactional
    public Map<String, Object> courseTeacherApprove(UUID tenantId, TenantPrincipal actor, UUID markId) {
        Map<String, Object> mark = mark(tenantId, markId);
        if (!actor.userAccountId().equals(mark.get("course_teacher_user_id"))) {
            throw new BusinessRuleViolationException("COURSE_TEACHER_REQUIRED", "Only the assigned course teacher may complete the first moderation tier.");
        }
        UUID markInstitutionId = institutionForSchedule(tenantId, (UUID) mark.get("exam_schedule_id"));
        // BLK-06 (retest 22 Dec): a school has no external examiner. The screen already hides this college step
        // for a school, but the server accepted it, and the mark then sat at MODERATION_PENDING where nobody could
        // decide it. A school's marks go straight to the Principal, so the college tier is refused here.
        if (isSchoolInstitution(tenantId, markInstitutionId)) {
            throw new BusinessRuleViolationException("MARKS_SINGLE_TIER_SCHOOL_ONLY",
                    "A school's marks go straight to the Principal for approval. There is no course-teacher step.");
        }
        authorize(tenantId, actor, "MARKS_SUBMIT", markInstitutionId);
        jdbc.update("""
                UPDATE app.exam_mark SET course_teacher_decision = 'APPROVED', status = 'MODERATION_PENDING',
                       updated_at = now(), updated_by = ?, row_version = row_version + 1
                 WHERE tenant_id = ? AND exam_mark_id = ? AND status = 'ENTERED'
                """, actor.userAccountId(), tenantId, markId);
        return mark(tenantId, markId);
    }

    @Transactional
    public Map<String, Object> externalModerate(UUID tenantId, TenantPrincipal actor, UUID markId,
            BigDecimal moderatedMarks, String decision, String comment) {
        Map<String, Object> mark = mark(tenantId, markId);
        UUID examiner = (UUID) mark.get("external_examiner_user_id");
        if (examiner == null || !examiner.equals(actor.userAccountId())) {
            throw new BusinessRuleViolationException("EXTERNAL_EXAMINER_REQUIRED", "Only the assigned external examiner may complete the second moderation tier.");
        }
        if (examiner.equals(mark.get("course_teacher_user_id"))) {
            throw new BusinessRuleViolationException("MODERATOR_INDEPENDENCE_REQUIRED", "The course teacher cannot moderate their own marks.");
        }
        if (!"APPROVED".equals(mark.get("course_teacher_decision"))) {
            throw new BusinessRuleViolationException("FIRST_TIER_PENDING", "Course-teacher approval is required before external moderation.");
        }
        if (!List.of("APPROVED", "REJECTED").contains(decision)) {
            throw new BusinessRuleViolationException("INVALID_MODERATION_DECISION", "Decision must be APPROVED or REJECTED.");
        }
        // Only the examiner named on the mark gets here. Asking for the upload right alone left every examiner who is not
        // the Examination Clerk stuck. No new mark can start on this path (UD-47); this only lets the old ones finish.
        authorizeAny(tenantId, actor, institutionForSchedule(tenantId, (UUID) mark.get("exam_schedule_id")),
                "MARKS_EXTERNAL_UPLOAD", "MARKS_ENTER", "EXAM_VIEW");
        BigDecimal max = jdbc.queryForObject("SELECT max_marks FROM app.exam_schedule WHERE tenant_id = ? AND exam_schedule_id = ?",
                BigDecimal.class, tenantId, mark.get("exam_schedule_id"));
        if ("APPROVED".equals(decision) && !Boolean.TRUE.equals(mark.get("is_absent"))
                && (moderatedMarks == null || moderatedMarks.signum() < 0 || moderatedMarks.compareTo(max) > 0)) {
            throw new BusinessRuleViolationException("INVALID_MODERATED_MARKS", "Moderated marks must be within the maximum marks.");
        }
        jdbc.update("""
                UPDATE app.exam_mark SET external_examiner_decision = ?, external_examiner_comment = ?,
                       moderated_marks = ?, status = ?, updated_at = now(), updated_by = ?,
                       row_version = row_version + 1
                 WHERE tenant_id = ? AND exam_mark_id = ? AND status = 'MODERATION_PENDING'
                """, decision, comment, moderatedMarks, "APPROVED".equals(decision) ? "APPROVED" : "REJECTED",
                actor.userAccountId(), tenantId, markId);
        return mark(tenantId, markId);
    }

    /**
     * BLK-06 (single-tier school marks approval). A school has no external examiner, so the two-tier
     * college flow (course-teacher submit -> external moderation) leaves its marks stuck at ENTERED and
     * results never publish. For a school, the subject teacher enters marks and the Principal (or anyone
     * holding MARKS_APPROVE_PRINCIPAL, e.g. an exam in-charge) approves them directly. This lists the marks
     * a Principal still has to decide, newest cycle first, so there is a queue instead of a dead end.
     */
    @Transactional(readOnly = true)
    public List<Map<String,Object>> marksAwaitingApproval(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        authorize(tenantId, actor, "MARKS_APPROVE_PRINCIPAL", institutionId);
        return jdbc.queryForList("""
                SELECT em.exam_mark_id, em.status, em.marks_obtained, em.is_absent,
                       em.course_teacher_user_id, es.exam_schedule_id, es.exam_date, es.max_marks,
                       ec.cycle_name, sub.subject_name AS subject_name, sc.class_name AS class_name,
                       sp.full_name AS student_name, sp.student_code
                  FROM app.exam_mark em
                  JOIN app.exam_schedule es ON es.tenant_id = em.tenant_id AND es.exam_schedule_id = em.exam_schedule_id
                  JOIN app.exam_cycle ec ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
                  LEFT JOIN app.course_offering co ON co.tenant_id = es.tenant_id AND co.course_offering_id = es.course_offering_id
                  LEFT JOIN app.subject sub ON sub.tenant_id = co.tenant_id AND sub.subject_id = co.subject_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id = co.tenant_id AND sc.class_id = co.class_id
                  JOIN app.student_profile sp ON sp.tenant_id = em.tenant_id AND sp.student_profile_id = em.student_profile_id
                 WHERE em.tenant_id = ? AND ec.institution_id = ?
                   AND (em.status = 'ENTERED' OR (em.status = 'MODERATION_PENDING' AND ?))
                 ORDER BY ec.start_date DESC, sub.subject_name, sp.full_name
                 LIMIT 500
                """, tenantId, institutionId, isSchoolInstitution(tenantId, institutionId));
    }

    /**
     * BLK-06 (closed on the retest of 22 Dec). Schools used to approve marks one at a time here. A school's marks now
     * follow the spec chain (D1 Part II §7, MARKS_SCHOOL): the teacher sends the paper for approval, the section's
     * Class Teacher reviews it, then the Principal approves it in Approvals. Approving one mark at a time skipped the
     * Class Teacher, so this path only explains where approval now happens. Colleges keep their two-tier moderation.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> principalApproveMarks(UUID tenantId, TenantPrincipal actor, UUID markId,
            String decision, String comment) {
        Map<String, Object> mark = mark(tenantId, markId);
        UUID institutionId = institutionForSchedule(tenantId, (UUID) mark.get("exam_schedule_id"));
        if (!isSchoolInstitution(tenantId, institutionId)) {
            throw new BusinessRuleViolationException("MARKS_SINGLE_TIER_SCHOOL_ONLY",
                    "Direct Principal approval is for schools. This institution uses course-teacher and external moderation.");
        }
        throw new BusinessRuleViolationException("MARKS_APPROVE_IN_APPROVALS",
                "Marks are now approved paper by paper. The teacher sends the paper for approval, "
                        + "the Class Teacher reviews it, and it then reaches the Principal in Approvals.");
    }

    private boolean isSchoolInstitution(UUID tenantId, UUID institutionId) {
        String type = jdbc.query("SELECT institution_type FROM app.institution WHERE tenant_id = ? AND institution_id = ?",
                rs -> rs.next() ? rs.getString(1) : null, tenantId, institutionId);
        return "SCHOOL".equalsIgnoreCase(type);
    }

    @Transactional(readOnly = true)
    public Map<String,Object> hallTicketPolicy(UUID tenantId,TenantPrincipal actor,UUID institutionId) {
        authorizeAny(tenantId,actor,institutionId,"HALL_TICKET_CHECKS_SET","HALL_TICKET_GENERATE","HALL_TICKET_OVERRIDE");
        List<Map<String,Object>> rows=jdbc.queryForList("SELECT attendance_check_enabled,fee_check_enabled,row_version FROM app.hall_ticket_check_policy WHERE tenant_id=? AND institution_id=?",tenantId,institutionId);
        return rows.isEmpty()?Map.of("attendance_check_enabled",true,"fee_check_enabled",true,"row_version",0):rows.get(0);
    }

    @Transactional
    public Map<String,Object> updateHallTicketPolicy(UUID tenantId,TenantPrincipal actor,UUID institutionId,
            boolean attendanceEnabled,boolean feeEnabled) {
        authorize(tenantId,actor,"HALL_TICKET_CHECKS_SET",institutionId);
        jdbc.update("""
                INSERT INTO app.hall_ticket_check_policy
                (tenant_id,hall_ticket_check_policy_id,institution_id,attendance_check_enabled,fee_check_enabled,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?)
                ON CONFLICT (tenant_id,institution_id)
                DO UPDATE SET attendance_check_enabled=EXCLUDED.attendance_check_enabled,
                              fee_check_enabled=EXCLUDED.fee_check_enabled,updated_by=EXCLUDED.updated_by,
                              row_version=app.hall_ticket_check_policy.row_version+1
                """,tenantId,UUID.randomUUID(),institutionId,attendanceEnabled,feeEnabled,actor.userAccountId(),actor.userAccountId());
        return hallTicketPolicy(tenantId,actor,institutionId);
    }

    @Transactional
    public Map<String,Object> generateHallTickets(UUID tenantId,TenantPrincipal actor,UUID cycleId) {
        UUID institutionId=jdbc.query("SELECT institution_id FROM app.exam_cycle WHERE tenant_id=? AND exam_cycle_id=?",
                rs->rs.next()?rs.getObject(1,UUID.class):null,tenantId,cycleId);
        if(institutionId==null) throw new ResourceNotFoundException("Exam cycle not found.");
        authorize(tenantId,actor,"HALL_TICKET_GENERATE",institutionId);
        Map<String,Object> cycle=jdbc.queryForMap("SELECT academic_session_id,semester_id FROM app.exam_cycle WHERE tenant_id=? AND exam_cycle_id=?",tenantId,cycleId);
        Map<String,Object> policy=jdbc.queryForMap("""
                SELECT COALESCE((SELECT attendance_check_enabled FROM app.hall_ticket_check_policy WHERE tenant_id=? AND institution_id=?),true) attendance_check_enabled,
                       COALESCE((SELECT fee_check_enabled FROM app.hall_ticket_check_policy WHERE tenant_id=? AND institution_id=?),true) fee_check_enabled
                """,tenantId,institutionId,tenantId,institutionId);
        List<Map<String,Object>> students=jdbc.queryForList("""
                SELECT DISTINCT p.student_profile_id,p.student_code
                  FROM app.student_enrollment e
                  JOIN app.student_profile p ON p.tenant_id=e.tenant_id AND p.institution_id=e.institution_id AND p.student_profile_id=e.student_profile_id
                  JOIN app.section s ON s.tenant_id=e.tenant_id AND s.institution_id=e.institution_id AND s.section_id=e.section_id
                 WHERE e.tenant_id=? AND e.institution_id=? AND e.academic_session_id=?
                   AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL AND p.status='ACTIVE'
                   AND (?::uuid IS NULL OR s.semester_id=?::uuid)
                 ORDER BY p.student_code
                """,tenantId,institutionId,cycle.get("academic_session_id"),cycle.get("semester_id"),cycle.get("semester_id"));
        // Tickets already made: true = eligible (also released or overridden, never touched again), false = withheld.
        Map<Object,Boolean> made=new java.util.HashMap<>();
        for(Map<String,Object> row:jdbc.queryForList("SELECT student_profile_id,is_eligible FROM app.hall_ticket WHERE tenant_id=? AND exam_cycle_id=?",tenantId,cycleId))
            made.put(row.get("student_profile_id"),Boolean.TRUE.equals(row.get("is_eligible")));
        int issued=0,withheld=0,released=0,stillWithheld=0;
        for(Map<String,Object> student:students) {
            UUID studentId=(UUID)student.get("student_profile_id");
            Boolean current=made.get(studentId);
            if(Boolean.TRUE.equals(current)) continue;
            String reason=holdReason(tenantId,institutionId,cycle.get("academic_session_id"),studentId,policy);
            boolean eligible="ELIGIBLE".equals(reason);
            if(current!=null) {
                // Withheld before: checked again. "AND is_eligible=false" so a release made meanwhile is never undone.
                if(eligible) released+=jdbc.update("UPDATE app.hall_ticket SET is_eligible=true,ineligible_reason='ELIGIBLE',issued_at=? WHERE tenant_id=? AND exam_cycle_id=? AND student_profile_id=? AND is_eligible=false",
                        java.sql.Timestamp.from(Instant.now()),tenantId,cycleId,studentId);
                else stillWithheld+=jdbc.update("UPDATE app.hall_ticket SET ineligible_reason=? WHERE tenant_id=? AND exam_cycle_id=? AND student_profile_id=? AND is_eligible=false",
                        reason,tenantId,cycleId,studentId);
                continue;
            }
            UUID ticketId=UUID.randomUUID();
            String hash=sha256(tenantId+":"+cycleId+":"+studentId+":"+UUID.randomUUID());
            String number="HT-"+UUID.randomUUID().toString().replace("-","").substring(0,16).toUpperCase();
            jdbc.update("""
                    INSERT INTO app.hall_ticket
                    (tenant_id,hall_ticket_id,exam_cycle_id,student_profile_id,ticket_number,is_eligible,ineligible_reason,qr_code_hash,issued_at,created_by)
                    VALUES (?,?,?,?,?,?,?,?,?,?)
                    """,tenantId,ticketId,cycleId,studentId,number,eligible,reason,hash,eligible?java.sql.Timestamp.from(Instant.now()):null,actor.userAccountId());
            if(eligible) issued++; else withheld++;
        }
        if(released>0 && auditLog!=null) {
            auditLog.record(new com.edu360.api.audit.AuditEntry(com.edu360.api.audit.AuditEventType.EDIT,"HALL_TICKET_GENERATE","EXAM_CYCLE",cycleId,
                    institutionId,null,Map.of("released",released,"stillWithheld",stillWithheld),released,"N","SUCCESS"));
        }
        return Map.of("generated",issued+withheld,"issued",issued,"withheld",withheld,"released",released,"stillWithheld",stillWithheld);
    }

    /** ELIGIBLE, or why the ticket is withheld under the institution's check settings. A check that cannot be read withholds. */
    private String holdReason(UUID tenantId,UUID institutionId,Object sessionId,UUID studentId,Map<String,Object> policy) {
        boolean eligible=true; String reason="ELIGIBLE";
        if(Boolean.TRUE.equals(policy.get("attendance_check_enabled"))) {
            try {
                Map<String,Object> attendance=jdbc.queryForMap("SELECT eligible FROM app.fn_attendance_exam_eligibility(?,?,(SELECT enrollment_id FROM app.student_enrollment WHERE tenant_id=? AND institution_id=? AND student_profile_id=? AND academic_session_id=? AND outcome='IN_PROGRESS' LIMIT 1))",
                        tenantId,institutionId,tenantId,institutionId,studentId,sessionId);
                if(!Boolean.TRUE.equals(attendance.get("eligible"))) {eligible=false;reason="ATTENDANCE_SHORTAGE";}
            } catch(Exception ex) { eligible=false;reason="ATTENDANCE_DATA_UNAVAILABLE"; }
        }
        if(eligible && Boolean.TRUE.equals(policy.get("fee_check_enabled"))) {
            try {
                // UD-42: only overdue fees hold a ticket, the same rule as report cards. fn_fee_balance answers 0 when there
                // is no fee account, so the account row is read too: no account gives no row, and the ticket is withheld.
                Boolean overdue=jdbc.queryForObject("SELECT app.fn_fee_balance(a.tenant_id,a.student_profile_id)>0 FROM app.student_fee_account a WHERE a.tenant_id=? AND a.student_profile_id=?",Boolean.class,tenantId,studentId);
                if(overdue==null) {eligible=false;reason="FEE_BALANCE_UNAVAILABLE";}
                else if(overdue) {eligible=false;reason="FEE_DUES";}
            } catch(org.springframework.dao.EmptyResultDataAccessException ex) {
                eligible=false;reason="FEE_BALANCE_UNAVAILABLE";
            } catch(DataAccessException ex) {
                eligible=false;reason="FEE_BALANCE_UNAVAILABLE";
            }
        }
        return reason;
    }

    @Transactional(readOnly = true)
    public List<Map<String,Object>> hallTickets(UUID tenantId,TenantPrincipal actor,UUID cycleId) {
        UUID institutionId=jdbc.query("SELECT institution_id FROM app.exam_cycle WHERE tenant_id=? AND exam_cycle_id=?",
                rs->rs.next()?rs.getObject(1,UUID.class):null,tenantId,cycleId);
        if(institutionId==null) throw new ResourceNotFoundException("Exam cycle not found.");
        authorizeAny(tenantId,actor,institutionId,"HALL_TICKET_GENERATE","HALL_TICKET_OVERRIDE");
        return jdbc.queryForList("""
                SELECT h.hall_ticket_id,h.ticket_number,h.is_eligible,h.ineligible_reason,
                       CASE h.ineligible_reason
                         WHEN 'ATTENDANCE_SHORTAGE' THEN 'Attendance is below the required threshold'
                         WHEN 'FEE_DUES' THEN 'Outstanding fee balance'
                         WHEN 'ATTENDANCE_DATA_UNAVAILABLE' THEN 'Attendance records could not be verified'
                         WHEN 'FEE_BALANCE_UNAVAILABLE' THEN 'Fee balance could not be verified'
                         WHEN 'ELIGIBLE' THEN 'Eligibility checks passed'
                         ELSE 'Eligibility checks require review'
                       END AS ineligible_reason_label,h.issued_at,
                       p.full_name,p.student_code,p.admission_id
                  FROM app.hall_ticket h JOIN app.student_profile p
                    ON p.tenant_id=h.tenant_id AND p.student_profile_id=h.student_profile_id
                 WHERE h.tenant_id=? AND h.exam_cycle_id=?
                 ORDER BY p.full_name,p.student_code
                """,tenantId,cycleId);
    }

    @Transactional
    public Map<String,Object> overrideHallTicket(UUID tenantId,TenantPrincipal actor,UUID ticketId,String reason) {
        if(reason==null||reason.isBlank()) throw new BusinessRuleViolationException("HALL_TICKET_OVERRIDE_REASON_REQUIRED","Enter a reason before releasing this withheld hall ticket.");
        Map<String,Object> ticket;
        try { ticket=jdbc.queryForMap("""
                SELECT h.is_eligible,h.exam_cycle_id,ec.institution_id
                  FROM app.hall_ticket h JOIN app.exam_cycle ec
                    ON ec.tenant_id=h.tenant_id AND ec.exam_cycle_id=h.exam_cycle_id
                 WHERE h.tenant_id=? AND h.hall_ticket_id=?
                """,tenantId,ticketId); }
        catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResourceNotFoundException("Hall ticket not found.");}
        UUID institutionId=(UUID)ticket.get("institution_id");
        authorize(tenantId,actor,"HALL_TICKET_OVERRIDE",institutionId);
        if(Boolean.TRUE.equals(ticket.get("is_eligible"))) throw new BusinessRuleViolationException("HALL_TICKET_ALREADY_ELIGIBLE","This hall ticket is already released.");
        int changed=jdbc.update("UPDATE app.hall_ticket SET is_eligible=true,ineligible_reason='ELIGIBLE',issued_at=now() WHERE tenant_id=? AND hall_ticket_id=? AND is_eligible=false",tenantId,ticketId);
        // Generating again may have released it since it was read: no override is recorded for that.
        if(changed==0) throw new BusinessRuleViolationException("HALL_TICKET_ALREADY_ELIGIBLE","This hall ticket is already released.");
        jdbc.update("""
                INSERT INTO app.hall_ticket_override
                (tenant_id,hall_ticket_override_id,institution_id,hall_ticket_id,reason,overridden_by_user_id,created_by)
                VALUES (?,?,?,?,?,?,?)
                """,tenantId,UUID.randomUUID(),institutionId,ticketId,reason.trim(),actor.userAccountId(),actor.userAccountId());
        return jdbc.queryForMap("SELECT hall_ticket_id,ticket_number,is_eligible,ineligible_reason,issued_at FROM app.hall_ticket WHERE tenant_id=? AND hall_ticket_id=?",tenantId,ticketId);
    }

    private static String sha256(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8))); }
        catch(Exception ex) { throw new IllegalStateException("Secure ticket fingerprint could not be generated.",ex); }
    }

    private Map<String, Object> mark(UUID tenantId, UUID markId) {
        try {
            return jdbc.queryForMap("SELECT * FROM app.exam_mark WHERE tenant_id = ? AND exam_mark_id = ?", tenantId, markId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Exam mark not found.");
        }
    }

    private UUID institutionForSchedule(UUID tenantId, UUID scheduleId) {
        UUID institutionId = jdbc.query("""
                SELECT ec.institution_id FROM app.exam_schedule es JOIN app.exam_cycle ec
                  ON ec.tenant_id = es.tenant_id AND ec.exam_cycle_id = es.exam_cycle_id
                 WHERE es.tenant_id = ? AND es.exam_schedule_id = ?
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, scheduleId);
        if (institutionId == null) throw new ResourceNotFoundException("Exam schedule not found.");
        return institutionId;
    }

    private void authorizeAny(UUID tenantId,TenantPrincipal actor,UUID institutionId,String... actions) {
        for(String action:actions) if(holds(tenantId,actor,action,institutionId)) return;
        throw new UnauthorizedException("You do not have permission to do this for this institution.");
    }

    private void authorize(UUID tenantId, TenantPrincipal actor, String action, UUID institutionId) {
        RbacPrincipal caller = new RbacPrincipal(tenantId, actor.userAccountId());
        permissions.authorize(caller, action, scope(caller, action, institutionId), RbacTarget.NONE);
    }

    private boolean holds(UUID tenantId, TenantPrincipal actor, String action, UUID institutionId) {
        RbacPrincipal caller = new RbacPrincipal(tenantId, actor.userAccountId());
        return permissions.can(caller, action, scope(caller, action, institutionId), RbacTarget.NONE).allowed();
    }

    /**
     * A Head of Department or a college teacher is assigned to a department, so these are checked there. Looking is then
     * limited to that department's papers and the papers they teach; marks stay limited to the subjects allocated to them.
     */
    private static final java.util.Set<String> OWN_DEPARTMENT_ACTIONS = java.util.Set.of("EXAM_VIEW", "MARKS_ENTER", "MARKS_SUBMIT");

    /** The caller's own department in this institution, or null when their role is not a department role here. */
    private RbacScope departmentScope(RbacPrincipal caller, UUID institutionId) {
        RbacScope own = permissions.ownScope(caller);
        return own != null && own.scopeType() == com.edu360.api.rbac.ScopeType.DEPARTMENT && institutionId != null
                && institutionId.equals(own.institutionId()) ? own : null;
    }

    /** NB-14: a role given for the whole university, such as the Controller, is checked there; every other role at the institution. */
    private RbacScope scope(RbacPrincipal caller, String action, UUID institutionId) {
        RbacScope department = OWN_DEPARTMENT_ACTIONS.contains(action) ? departmentScope(caller, institutionId) : null;
        if (department != null) return department;
        return java.util.Objects.requireNonNullElse(permissions.targetScope(caller, institutionId, null), RbacScope.institution(institutionId));
    }

    public record ExamCycleRequest(UUID institutionId, UUID academicSessionId, UUID semesterId,
            String name, String cycleType, java.time.LocalDate startDate, java.time.LocalDate endDate) {}
    /** {@code rowVersion} is the version the user was looking at; a different one is refused. */
    public record ExamCycleUpdateRequest(String name, String cycleType, java.time.LocalDate startDate,
            java.time.LocalDate endDate, Integer rowVersion) {}
    public record ExamScheduleUpdateRequest(java.time.LocalDate examDate, java.time.LocalTime startTime,
            java.time.LocalTime endTime, BigDecimal maxMarks, BigDecimal passMarks, UUID roomId, Integer rowVersion,
            UUID examPatternId) {
        public ExamScheduleUpdateRequest(LocalDate examDate, java.time.LocalTime startTime, java.time.LocalTime endTime,
                BigDecimal maxMarks, BigDecimal passMarks, UUID roomId, Integer rowVersion) {
            this(examDate, startTime, endTime, maxMarks, passMarks, roomId, rowVersion, null);
        }
    }
    public record ExamScheduleRequest(UUID examCycleId, UUID courseOfferingId, java.time.LocalDate examDate,
            java.time.LocalTime startTime, java.time.LocalTime endTime, BigDecimal maxMarks,
            BigDecimal passMarks, UUID roomId, UUID examPatternId) {
        public ExamScheduleRequest(UUID examCycleId, UUID courseOfferingId, LocalDate examDate, java.time.LocalTime startTime,
                java.time.LocalTime endTime, BigDecimal maxMarks, BigDecimal passMarks, UUID roomId) {
            this(examCycleId, courseOfferingId, examDate, startTime, endTime, maxMarks, passMarks, roomId, null);
        }
    }
    public record MarksEntryRequest(UUID examScheduleId, UUID studentProfileId, BigDecimal marksObtained,
            boolean isAbsent, UUID externalExaminerUserId, List<PartMark> parts) {
        public MarksEntryRequest(UUID examScheduleId, UUID studentProfileId, BigDecimal marksObtained, boolean isAbsent,
                UUID externalExaminerUserId) {
            this(examScheduleId, studentProfileId, marksObtained, isAbsent, externalExaminerUserId, null);
        }
    }
    /** The marks of one part of a paper that follows an exam pattern. */
    public record PartMark(UUID componentId, BigDecimal marks) {}
}
