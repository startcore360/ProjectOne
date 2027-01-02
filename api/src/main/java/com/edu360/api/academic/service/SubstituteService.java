package com.edu360.api.academic.service;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.selfservice.InAppNotifier;
import com.edu360.api.selfservice.StaffLeaveReadPort;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * WHAT: substitute teachers (SUBSTITUTE_ASSIGN, UD-55). One cover is for one subject of a class, or for the class
 * teacher's daily register, on chosen dates (one day is enough). It can be ended early.
 *
 * <p>The database refuses overlaps and the original teacher as well (migration 175); this class says why in plain words.
 * A cover is active while ended_at is empty. Attendance and the timetable read covers through {@link SubstituteCovers}.
 */
@Service
public class SubstituteService {
    static final String ACTION = "SUBSTITUTE_ASSIGN";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH);

    /** What is covered: names, the teacher who normally does it, and the department that decides who may set it. */
    private static final String TARGET_COLUMNS = """
            su.subject_name,trim(COALESCE(sc.class_name,concat_ws(' ',pr.program_name,sem.label),'')||' '||COALESCE(sec.section_name,sg.group_name,'')) AS class_name,
            COALESCE(op.full_name,ou.display_name) AS original_name,COALESCE(op.user_account_id,ou.user_account_id) AS original_user,
            op.staff_profile_id AS original_profile,pr.department_id
            """;
    /** Needs an alias x with tenant_id, allocation_id and register_section_id. */
    private static final String TARGET_JOINS = """
              LEFT JOIN app.subject_allocation al ON al.tenant_id=x.tenant_id AND al.subject_allocation_id=x.allocation_id
              LEFT JOIN app.course_offering co ON co.tenant_id=al.tenant_id AND co.course_offering_id=al.course_offering_id
              LEFT JOIN app.subject su ON su.tenant_id=co.tenant_id AND su.subject_id=co.subject_id
              LEFT JOIN app.section sec ON sec.tenant_id=x.tenant_id AND sec.section_id=COALESCE(x.register_section_id,al.section_id)
              LEFT JOIN app.subject_group sg ON sg.tenant_id=al.tenant_id AND sg.subject_group_id=al.subject_group_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=x.tenant_id AND sc.class_id=COALESCE(sec.class_id,co.class_id)
              LEFT JOIN app.semester sem ON sem.tenant_id=x.tenant_id AND sem.semester_id=COALESCE(sec.semester_id,co.semester_id)
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
              LEFT JOIN app.staff_assignment oa ON oa.tenant_id=al.tenant_id AND oa.staff_assignment_id=al.staff_assignment_id
              LEFT JOIN app.user_account ou ON ou.tenant_id=x.tenant_id AND x.register_section_id IS NOT NULL AND ou.user_account_id=sec.class_teacher_user_id
              LEFT JOIN app.staff_profile op ON op.tenant_id=x.tenant_id
               AND (op.staff_profile_id=oa.staff_profile_id OR (x.register_section_id IS NOT NULL AND op.user_account_id=sec.class_teacher_user_id))
              LEFT JOIN app.academic_session ay ON ay.tenant_id=x.tenant_id AND ay.academic_session_id=COALESCE(sec.academic_session_id,co.academic_session_id)
            """;

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private AuditLogService audit;
    private InAppNotifier notifier;
    private StaffLeaveReadPort leave;

    public SubstituteService(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    @Autowired(required = false) public void setAudit(AuditLogService audit) { this.audit = audit; }
    @Autowired(required = false) public void setInAppNotifier(InAppNotifier notifier) { this.notifier = notifier; }
    @Autowired(required = false) public void setLeaveReadPort(StaffLeaveReadPort leave) { this.leave = leave; }

    /** Exactly one of subjectAllocationId (one subject) and sectionId (the class teacher's daily register). */
    public record AssignRequest(UUID institutionId, UUID subjectAllocationId, UUID sectionId, UUID staffAssignmentId,
            LocalDate startDate, LocalDate endDate) {}

    private record Target(UUID tenant, UUID institution, UUID allocation, UUID section, String subject, String className,
            String originalName, UUID originalUser, UUID originalProfile, UUID department, LocalDate yearStart, LocalDate yearEnd) {
        String what() { return allocation == null ? "the daily register of " + className : subject + " of " + className; }
    }

    private record Teacher(UUID assignment, UUID profile, UUID user, String name, String designation, boolean sameSubject) {}

    // ---------------------------------------------------------------- reading

    /** Current and coming covers; with past, those that finished or were ended in the last 90 days. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(UUID tenant, TenantPrincipal actor, UUID institution, boolean past) {
        UUID department = authorizeOwn(tenant, actor, institution);
        return jdbc.query("""
                SELECT x.*,sp.full_name AS substitute_name,eu.display_name AS ended_by_name,x.start_date>CURRENT_DATE AS upcoming,
                """ + TARGET_COLUMNS + """
                  FROM (SELECT s.*,s.subject_allocation_id AS allocation_id,s.section_id AS register_section_id FROM app.substitute_assignment s) x
                """ + TARGET_JOINS + """
                  JOIN app.staff_assignment st ON st.tenant_id=x.tenant_id AND st.staff_assignment_id=x.substitute_staff_assignment_id
                  JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
                  LEFT JOIN app.user_account eu ON eu.tenant_id=x.tenant_id AND eu.user_account_id=x.ended_by
                 WHERE x.tenant_id=? AND x.institution_id=? AND (?::uuid IS NULL OR pr.department_id=?::uuid)
                   AND CASE WHEN ? THEN (x.ended_at IS NOT NULL OR x.end_date<CURRENT_DATE) AND x.end_date>=CURRENT_DATE-90
                            ELSE x.ended_at IS NULL AND x.end_date>=CURRENT_DATE END
                 ORDER BY x.start_date,class_name,su.subject_name
                """, (rs, i) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", rs.getObject("substitute_assignment_id", UUID.class));
            row.put("kind", rs.getObject("allocation_id") == null ? "REGISTER" : "SUBJECT");
            row.put("subjectName", rs.getString("subject_name"));
            row.put("className", rs.getString("class_name"));
            row.put("originalTeacher", rs.getString("original_name"));
            row.put("substituteTeacher", rs.getString("substitute_name"));
            row.put("startDate", rs.getObject("start_date", LocalDate.class));
            row.put("endDate", rs.getObject("end_date", LocalDate.class));
            row.put("forLeave", rs.getObject("leave_request_id") != null);
            boolean ended = rs.getObject("ended_at") != null;
            row.put("state", ended ? "ENDED" : past ? "FINISHED" : rs.getBoolean("upcoming") ? "UPCOMING" : "ACTIVE");
            row.put("endedBy", rs.getString("ended_by_name"));
            return row;
        }, tenant, institution, department, department, past);
    }

    /** What can be covered: subjects with a published period, and classes with a class teacher, in a year that is not over. */
    @Transactional(readOnly = true)
    public Map<String, Object> targets(UUID tenant, TenantPrincipal actor, UUID institution) {
        UUID department = authorizeOwn(tenant, actor, institution);
        RowMapper<Map<String, Object>> row = (rs, i) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", rs.getObject("id", UUID.class));
            item.put("subjectName", rs.getString("subject_name"));
            item.put("className", rs.getString("class_name"));
            item.put("teacherName", rs.getString("original_name"));
            return item;
        };
        String from = TARGET_JOINS + " WHERE ay.end_date>=CURRENT_DATE AND (?::uuid IS NULL OR pr.department_id=?::uuid) ORDER BY class_name,su.subject_name";
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("today", today());
        answer.put("subjects", jdbc.query("SELECT x.allocation_id AS id," + TARGET_COLUMNS + """
                  FROM (SELECT a.tenant_id,a.subject_allocation_id AS allocation_id,NULL::uuid AS register_section_id FROM app.subject_allocation a
                         WHERE a.tenant_id=? AND a.institution_id=? AND a.status='ACTIVE'
                           AND EXISTS (SELECT 1 FROM app.timetable_slot ts WHERE ts.tenant_id=a.tenant_id
                                AND ts.subject_allocation_id=a.subject_allocation_id AND ts.status='PUBLISHED')) x
                """ + from, row, tenant, institution, department, department));
        answer.put("registers", jdbc.query("SELECT x.register_section_id AS id," + TARGET_COLUMNS + """
                  FROM (SELECT s.tenant_id,NULL::uuid AS allocation_id,s.section_id AS register_section_id FROM app.section s
                         WHERE s.tenant_id=? AND s.institution_id=? AND s.status='ACTIVE' AND s.class_teacher_user_id IS NOT NULL) x
                """ + from, row, tenant, institution, department, department));
        return answer;
    }

    /** Teachers who could cover, free ones first, then teachers of the same subject; the others with the reason. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> teachers(UUID tenant, TenantPrincipal actor, UUID institution, UUID allocation,
            UUID section, LocalDate start, LocalDate end) {
        Target target = target(tenant, institution, allocation, section);
        authorize(tenant, actor, institution, target.department());
        checkDates(target, start, end);
        Map<UUID, String> busy = busy(target, start, end);
        Set<UUID> away = away(tenant, institution, start, end);
        List<Map<String, Object>> free = new ArrayList<>(), others = new ArrayList<>();
        for (Teacher teacher : candidates(target, start, end, null)) {
            if (isOriginal(target, teacher)) continue;
            String reason = away.contains(teacher.profile()) ? "On approved leave" : busy.get(teacher.profile());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("staffAssignmentId", teacher.assignment());
            row.put("name", teacher.name());
            row.put("designation", teacher.designation());
            row.put("sameSubject", teacher.sameSubject());
            row.put("free", reason == null);
            row.put("reason", reason);
            (reason == null ? free : others).add(row);
        }
        free.addAll(others);
        return free;
    }

    // ---------------------------------------------------------------- writing

    @Transactional
    public Map<String, Object> assign(UUID tenant, TenantPrincipal actor, AssignRequest request) {
        Target target = target(tenant, request.institutionId(), request.subjectAllocationId(), request.sectionId());
        authorize(tenant, actor, request.institutionId(), target.department());
        LocalDate start = request.startDate(), end = request.endDate() == null ? request.startDate() : request.endDate();
        checkDates(target, start, end);
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "substitute:" + tenant);
        if (target.originalUser() == null) {
            throw rule("SUBSTITUTE_NO_TEACHER", "No teacher is set for " + target.what() + " yet. Set the teacher first; a substitute only stands in for someone.", null);
        }
        Teacher teacher = candidates(target, start, end, request.staffAssignmentId()).stream().findFirst().orElseThrow(() ->
                rule("SUBSTITUTE_TEACHER_NOT_ACTIVE", "This person cannot take attendance here on those dates. Choose an active teacher with a sign-in.", "staffAssignmentId"));
        if (isOriginal(target, teacher)) {
            throw rule("SUBSTITUTE_IS_ORIGINAL_TEACHER", teacher.name() + " already takes " + target.what() + ". Choose another teacher.", "staffAssignmentId");
        }
        String taken = jdbc.query("""
                SELECT sp.full_name||', '||to_char(sub.start_date,'FMDD Mon YYYY')||' to '||to_char(sub.end_date,'FMDD Mon YYYY')
                  FROM app.substitute_assignment sub
                  JOIN app.staff_assignment st ON st.tenant_id=sub.tenant_id AND st.staff_assignment_id=sub.substitute_staff_assignment_id
                  JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
                 WHERE sub.tenant_id=? AND COALESCE(sub.subject_allocation_id,sub.section_id)=? AND sub.ended_at IS NULL
                   AND sub.start_date<=? AND sub.end_date>=? ORDER BY sub.start_date LIMIT 1
                """, rs -> rs.next() ? rs.getString(1) : null, tenant, target.allocation() == null ? target.section() : target.allocation(), end, start);
        if (taken != null) {
            throw rule("SUBSTITUTE_ALREADY_SET", "There is already a substitute for " + target.what() + ": " + taken
                    + ". End that one first, or choose other dates.", "startDate");
        }
        if (target.allocation() != null && !hasPeriod(target, start, end)) {
            throw rule("SUBSTITUTE_NO_PERIOD", target.what() + " has no period in the published timetable on the chosen dates.", "startDate");
        }
        if (away(tenant, target.institution(), start, end).contains(teacher.profile())) {
            throw rule("SUBSTITUTE_ON_LEAVE", teacher.name() + " is on approved leave on those dates. Choose another teacher.", "staffAssignmentId");
        }
        String busy = busy(target, start, end).get(teacher.profile());
        if (busy != null) {
            throw rule("SUBSTITUTE_TEACHER_BUSY", teacher.name() + " is not free: " + busy + ". Choose another teacher or other dates.", "staffAssignmentId");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app.substitute_assignment(tenant_id,substitute_assignment_id,institution_id,subject_allocation_id,section_id,
                 substitute_staff_assignment_id,start_date,end_date,leave_request_id,created_by,updated_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """, tenant, id, target.institution(), target.allocation(), target.section(), teacher.assignment(), start, end,
                leaveBehind(target, start, end), actor.userAccountId(), actor.userAccountId());
        record(AuditEventType.SUBSTITUTE_ASSIGNED, target.institution(), id, null, Map.of("covers", target.what(),
                "substitute", teacher.name(), "from", start.toString(), "to", end.toString()));
        String when = dates(start, end);
        tell(tenant, target.institution(), actor.userAccountId(), id, "SUBSTITUTE_ASSIGNED", List.of(
                new Notice(teacher.user(), "You are a substitute teacher", "You take " + target.what() + " in place of "
                        + target.originalName() + ", " + when + ". You can mark attendance for it on those days."),
                new Notice(target.originalUser(), "A substitute is set for your class", teacher.name() + " takes " + target.what() + ", " + when + ".")));
        return Map.of("id", id, "covers", target.what(), "substituteTeacher", teacher.name(), "startDate", start, "endDate", end);
    }

    @Transactional
    public void end(UUID tenant, TenantPrincipal actor, UUID id) {
        List<Cover> found = covers(tenant, "x.substitute_assignment_id=?", id);
        if (found.isEmpty()) throw new ResourceNotFoundException("Substitute not found.");
        Cover cover = found.get(0);
        authorize(tenant, actor, cover.target().institution(), cover.target().department());
        if (cover.ended()) throw rule("SUBSTITUTE_ALREADY_ENDED", "This substitute was already ended. Refresh the page.", null);
        if (cover.end().isBefore(today())) throw rule("SUBSTITUTE_FINISHED", "This substitute already finished on " + cover.end().format(DAY) + ".", null);
        finish(tenant, actor.userAccountId(), cover, "It was ended early.");
    }

    /**
     * For the leave work: when an approved leave is cancelled, its covers that are not over end too. The caller has already
     * checked its own right, so none is checked here. Returns how many covers were ended.
     */
    @Transactional
    public int endForLeave(UUID tenantId, UUID leaveRequestId, UUID actorId) {
        List<Cover> open = covers(tenantId, "x.leave_request_id=? AND x.ended_at IS NULL AND x.end_date>=CURRENT_DATE", leaveRequestId);
        open.forEach(cover -> finish(tenantId, actorId, cover, "The leave was cancelled."));
        return open.size();
    }

    private void finish(UUID tenant, UUID actor, Cover cover, String why) {
        int changed = jdbc.update("""
                UPDATE app.substitute_assignment SET ended_at=now(),ended_by=?,updated_by=?,updated_at=now()
                 WHERE tenant_id=? AND substitute_assignment_id=? AND ended_at IS NULL
                """, actor, actor, tenant, cover.id());
        if (changed == 0) return;
        Target target = cover.target();
        record(AuditEventType.SUBSTITUTE_ENDED, target.institution(), cover.id(), Map.of("covers", target.what(), "substitute", cover.name()),
                Map.of("reason", why));
        String when = dates(cover.start(), cover.end());
        tell(tenant, target.institution(), actor, cover.id(), "SUBSTITUTE_ENDED", List.of(
                new Notice(cover.user(), "You are no longer the substitute", "You no longer take " + target.what() + " (" + when + "). " + why),
                new Notice(target.originalUser(), "The substitute for your class ended", cover.name() + " no longer takes " + target.what() + " (" + when + "). " + why)));
    }

    // ---------------------------------------------------------------- rules

    private record Cover(UUID id, Target target, UUID user, String name, LocalDate start, LocalDate end, boolean ended) {}

    private List<Cover> covers(UUID tenant, String where, UUID id) {
        return jdbc.query("""
                SELECT x.*,ay.start_date AS year_start,ay.end_date AS year_end,sp.user_account_id AS substitute_user,sp.full_name AS substitute_name,
                """ + TARGET_COLUMNS + """
                  FROM (SELECT s.*,s.subject_allocation_id AS allocation_id,s.section_id AS register_section_id FROM app.substitute_assignment s) x
                """ + TARGET_JOINS + """
                  JOIN app.staff_assignment st ON st.tenant_id=x.tenant_id AND st.staff_assignment_id=x.substitute_staff_assignment_id
                  JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
                 WHERE x.tenant_id=? AND
                """ + where, (rs, i) -> new Cover(rs.getObject("substitute_assignment_id", UUID.class), readTarget(rs, tenant),
                rs.getObject("substitute_user", UUID.class), rs.getString("substitute_name"), rs.getObject("start_date", LocalDate.class),
                rs.getObject("end_date", LocalDate.class), rs.getObject("ended_at") != null), tenant, id);
    }

    private Target target(UUID tenant, UUID institution, UUID allocation, UUID section) {
        if ((allocation == null) == (section == null)) {
            throw rule("VALIDATION_FAILED", "Choose one subject, or one class for the daily register.", "subjectAllocationId");
        }
        List<Target> found = jdbc.query("SELECT x.*,ay.start_date AS year_start,ay.end_date AS year_end," + TARGET_COLUMNS + """
                  FROM (SELECT ?::uuid AS tenant_id,?::uuid AS institution_id,?::uuid AS allocation_id,?::uuid AS register_section_id) x
                """ + TARGET_JOINS + """
                 WHERE CASE WHEN x.allocation_id IS NOT NULL THEN al.institution_id=x.institution_id AND al.status='ACTIVE'
                            ELSE sec.institution_id=x.institution_id AND sec.status='ACTIVE' END
                """, (rs, i) -> readTarget(rs, tenant), tenant, institution, allocation, section);
        if (found.isEmpty()) throw new ResourceNotFoundException("This subject or class is no longer in use. Refresh the page.");
        return found.get(0);
    }

    private static Target readTarget(java.sql.ResultSet rs, UUID tenant) throws java.sql.SQLException {
        return new Target(tenant, rs.getObject("institution_id", UUID.class), rs.getObject("allocation_id", UUID.class),
                rs.getObject("register_section_id", UUID.class), rs.getString("subject_name"), rs.getString("class_name"),
                rs.getString("original_name"), rs.getObject("original_user", UUID.class), rs.getObject("original_profile", UUID.class),
                rs.getObject("department_id", UUID.class), rs.getObject("year_start", LocalDate.class), rs.getObject("year_end", LocalDate.class));
    }

    private void checkDates(Target target, LocalDate start, LocalDate end) {
        if (start == null) throw rule("VALIDATION_FAILED", "Choose the first day.", "startDate");
        if (end == null || end.isBefore(start)) throw rule("VALIDATION_FAILED", "The last day cannot be before the first day.", "endDate");
        if (start.isBefore(today())) throw rule("SUBSTITUTE_DATE_PAST", "The first day is in the past. Choose today or a later day.", "startDate");
        if (start.isBefore(target.yearStart()) || end.isAfter(target.yearEnd())) {
            throw rule("SUBSTITUTE_OUTSIDE_SCHOOL_YEAR", "Choose days inside the academic year, " + target.yearStart().format(DAY) + " to "
                    + target.yearEnd().format(DAY) + ".", "endDate");
        }
    }

    /** Active people with a sign-in and a role that may mark attendance here, on all the dates. */
    private List<Teacher> candidates(Target target, LocalDate start, LocalDate end, UUID only) {
        Set<UUID> seen = new HashSet<>();
        return jdbc.query("""
                SELECT st.staff_assignment_id,sp.staff_profile_id,sp.user_account_id,sp.full_name,st.designation,
                       EXISTS (SELECT 1 FROM app.subject_allocation other
                         JOIN app.course_offering oo ON oo.tenant_id=other.tenant_id AND oo.course_offering_id=other.course_offering_id
                         JOIN app.staff_assignment os ON os.tenant_id=other.tenant_id AND os.staff_assignment_id=other.staff_assignment_id
                        WHERE other.tenant_id=st.tenant_id AND other.status='ACTIVE' AND os.staff_profile_id=sp.staff_profile_id
                          AND oo.subject_id=(SELECT co.subject_id FROM app.subject_allocation a JOIN app.course_offering co
                             ON co.tenant_id=a.tenant_id AND co.course_offering_id=a.course_offering_id
                             WHERE a.tenant_id=st.tenant_id AND a.subject_allocation_id=?::uuid)) AS same_subject
                  FROM app.staff_assignment st
                  JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
                  JOIN app.user_account ua ON ua.tenant_id=sp.tenant_id AND ua.user_account_id=sp.user_account_id AND ua.status='ACTIVE'
                 WHERE st.tenant_id=? AND (st.institution_id IS NULL OR st.institution_id=?) AND st.status='ACTIVE' AND sp.employment_status='ACTIVE'
                   AND st.effective_from<=? AND (st.effective_to IS NULL OR st.effective_to>=?)
                   AND (?::uuid IS NULL OR st.staff_assignment_id=?::uuid)
                   AND EXISTS (SELECT 1 FROM app.user_role_assignment ura
                        JOIN app.role_action ra ON ra.tenant_id=ura.tenant_id AND ra.role_definition_id=ura.role_definition_id AND ra.action_code='ATTENDANCE_MARK'
                       WHERE ura.tenant_id=st.tenant_id AND ura.user_account_id=sp.user_account_id AND ura.status='ACTIVE'
                         AND (ura.scope_type='TENANT' OR ura.institution_id=?))
                 ORDER BY same_subject DESC,sp.full_name,st.effective_from
                """, (rs, i) -> new Teacher(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                rs.getString(4), rs.getString(5), rs.getBoolean(6)), target.allocation(), target.tenant(), target.institution(), start, end,
                only, only, target.institution()).stream().filter(teacher -> seen.add(teacher.profile())).toList();
    }

    private static boolean isOriginal(Target target, Teacher teacher) {
        return Objects.equals(teacher.profile(), target.originalProfile()) || Objects.equals(teacher.user(), target.originalUser());
    }

    /** The published periods of the covered subject, one row for each day they are held. */
    private static final String NEEDED = """
            WITH needed AS (
              SELECT d.day::date AS day,ts.timetable_slot_id,ts.start_time,ts.end_time,ts.period_no
                FROM generate_series(?::date,?::date,interval '1 day') AS d(day)
                JOIN app.timetable_slot ts ON ts.tenant_id=? AND ts.subject_allocation_id=? AND ts.status='PUBLISHED'
                 AND ts.day_of_week=extract(isodow FROM d.day) AND d.day::date>=ts.valid_from AND (ts.valid_to IS NULL OR d.day::date<=ts.valid_to))
            """;

    private boolean hasPeriod(Target target, LocalDate start, LocalDate end) {
        return Boolean.TRUE.equals(jdbc.queryForObject(NEEDED + "SELECT EXISTS(SELECT 1 FROM needed)", Boolean.class,
                start, end, target.tenant(), target.allocation()));
    }

    /**
     * Staff who already teach, or already cover, at the time of a needed period; with where. A period somebody else covers
     * that day does not count. The daily register has no period, so nobody is busy for it.
     */
    private Map<UUID, String> busy(Target target, LocalDate start, LocalDate end) {
        Map<UUID, String> busy = new LinkedHashMap<>();
        if (target.allocation() == null) return busy;
        jdbc.query(NEEDED + """
                SELECT COALESCE(cover_staff.staff_profile_id,o.teacher_id,own.staff_profile_id) AS profile,n.day,n.period_no,
                       trim(COALESCE(sc.class_name,sem.label,'')||' '||COALESCE(sec.section_name,sg.group_name,'')) AS class_name
                  FROM needed n
                  JOIN app.timetable_slot o ON o.tenant_id=? AND o.status='PUBLISHED' AND o.day_of_week=extract(isodow FROM n.day)
                   AND n.day>=o.valid_from AND (o.valid_to IS NULL OR n.day<=o.valid_to)
                   AND o.start_time<n.end_time AND o.end_time>n.start_time AND o.timetable_slot_id<>n.timetable_slot_id
                  JOIN app.subject_allocation oa ON oa.tenant_id=o.tenant_id AND oa.subject_allocation_id=o.subject_allocation_id AND oa.status='ACTIVE'
                  JOIN app.staff_assignment own ON own.tenant_id=oa.tenant_id AND own.staff_assignment_id=oa.staff_assignment_id
                  LEFT JOIN app.substitute_assignment cover ON cover.tenant_id=o.tenant_id AND cover.subject_allocation_id=o.subject_allocation_id
                   AND cover.ended_at IS NULL AND n.day BETWEEN cover.start_date AND cover.end_date
                  LEFT JOIN app.staff_assignment cover_staff ON cover_staff.tenant_id=cover.tenant_id
                   AND cover_staff.staff_assignment_id=cover.substitute_staff_assignment_id
                  LEFT JOIN app.section sec ON sec.tenant_id=o.tenant_id AND sec.section_id=o.section_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.semester_id=sec.semester_id
                  LEFT JOIN app.subject_group sg ON sg.tenant_id=o.tenant_id AND sg.subject_group_id=o.subject_group_id
                 ORDER BY n.day,n.period_no
                """, rs -> {
            busy.putIfAbsent(rs.getObject("profile", UUID.class), "teaches " + rs.getString("class_name") + " in period "
                    + rs.getInt("period_no") + " on " + rs.getObject("day", LocalDate.class).format(DAY));
        }, start, end, target.tenant(), target.allocation(), target.tenant());
        return busy;
    }

    private Set<UUID> away(UUID tenant, UUID institution, LocalDate start, LocalDate end) {
        Set<UUID> away = new HashSet<>();
        if (leave != null) leave.approvedLeavePeriods(tenant, institution, start, end).forEach(period -> away.add(period.staffProfileId()));
        return away;
    }

    /** The approved leave of the original teacher that spans all the dates, so cancelling it also ends this cover. */
    private UUID leaveBehind(Target target, LocalDate start, LocalDate end) {
        return target.originalProfile() == null ? null : jdbc.query("""
                SELECT leave_request_id FROM app.leave_request
                 WHERE tenant_id=? AND for_staff_profile_id=? AND status='APPROVED' AND start_date<=? AND end_date>=?
                 ORDER BY start_date DESC LIMIT 1
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, target.tenant(), target.originalProfile(), start, end);
    }

    private LocalDate today() { return jdbc.queryForObject("SELECT CURRENT_DATE", LocalDate.class); }

    private static String dates(LocalDate start, LocalDate end) {
        return start.equals(end) ? "on " + start.format(DAY) : "from " + start.format(DAY) + " to " + end.format(DAY);
    }

    private static BusinessRuleViolationException rule(String code, String message, String field) {
        return field == null ? new BusinessRuleViolationException(code, message) : new BusinessRuleViolationException(code, message, field);
    }

    // ---------------------------------------------------------------- permission, history, notices

    private void authorize(UUID tenant, TenantPrincipal actor, UUID institution, UUID department) {
        RbacPrincipal caller = new RbacPrincipal(tenant, actor.userAccountId());
        permissions.authorize(caller, ACTION, permissions.targetScope(caller, institution, department), RbacTarget.NONE);
    }

    /** Checks the right for the institution and returns the only department the caller may see; null means all. */
    private UUID authorizeOwn(UUID tenant, TenantPrincipal actor, UUID institution) {
        RbacScope own = permissions.ownScope(new RbacPrincipal(tenant, actor.userAccountId()));
        if (own.institutionId() != null && !own.institutionId().equals(institution)) {
            throw new UnauthorizedException("You can only set substitutes in your own institution.");
        }
        authorize(tenant, actor, institution, own.departmentId());
        return own.departmentId();
    }

    private void record(AuditEventType type, UUID institution, UUID id, Map<String, Object> before, Map<String, Object> after) {
        if (audit != null) audit.record(new AuditEntry(type, ACTION, "SUBSTITUTE_ASSIGNMENT", id, institution, before, after, 1, "N", "SUCCESS"));
    }

    private record Notice(UUID to, String title, String body) {}

    /** After the change is saved, so nobody is told about something that was then undone. */
    private void tell(UUID tenant, UUID institution, UUID actor, UUID id, String trigger, List<Notice> notices) {
        if (notifier == null) return;
        Runnable send = () -> notices.stream().filter(notice -> notice.to() != null).forEach(notice -> notifier.notify(tenant, notice.to(),
                institution, trigger, notice.title(), notice.body(), "SUBSTITUTE_ASSIGNMENT", id, actor, "NORMAL", trigger + "-" + id + "-" + notice.to()));
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            send.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { send.run(); }
        });
    }
}
