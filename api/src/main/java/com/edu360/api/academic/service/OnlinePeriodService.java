package com.edu360.api.academic.service;

import com.edu360.api.academic.meeting.MeetingProvider;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * WHAT: online periods (ONLINE_PERIOD_SET, UD-45): switch a period online or back, create its meeting through the
 * connected meeting app, and give the teacher (or today's substitute) the link of today's class.
 * Typed links stay with {@link TimetableService#createMeetingLink}; both save through it, so the same checks count.
 */
@Service
public class OnlinePeriodService {
    private static final String ACTION = "ONLINE_PERIOD_SET";
    private static final Logger log = LoggerFactory.getLogger(OnlinePeriodService.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE d MMM yyyy", Locale.ENGLISH);

    private final JdbcTemplate jdbc;
    private final TimetableService timetable;
    private final SubstituteCovers covers;
    private MeetingProvider provider;
    private AuditLogService audit;

    public OnlinePeriodService(JdbcTemplate jdbc, TimetableService timetable, SubstituteCovers covers) {
        this.jdbc = jdbc;
        this.timetable = timetable;
        this.covers = covers;
    }

    /** Without one, no meeting app is connected: that is the default. */
    @Autowired(required = false) public void setProvider(MeetingProvider provider) { this.provider = provider; }
    @Autowired(required = false) public void setAudit(AuditLogService audit) { this.audit = audit; }

    private record Period(UUID id, UUID institution, UUID allocation, UUID section, String status, boolean online, int weekday,
            LocalTime start, LocalTime end, String subject, UUID teacherUser, LocalDate today,
            LocalDate next) {}

    /** What the online part of one period looks like now, for the person who sets it. */
    @Transactional(readOnly = true)
    public Map<String, Object> details(UUID tenant, TenantPrincipal actor, UUID slot) {
        Period period = period(tenant, slot);
        authorize(tenant, actor, period);
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("online", period.online());
        answer.put("connected", provider != null);
        answer.put("nextDate", period.next());
        answer.put("links", jdbc.query("""
                SELECT occurrence_date,provider FROM app.meeting_link
                 WHERE tenant_id=? AND timetable_slot_id=? AND status='CREATED' AND occurrence_date>=CURRENT_DATE
                 ORDER BY occurrence_date
                """, (rs, i) -> Map.of("date", rs.getObject(1, LocalDate.class), "provider", rs.getString(2)), tenant, slot));
        return answer;
    }

    /**
     * Switches one period online or back to the classroom, also after it is published. Back to the classroom cancels the
     * links that are still to come. With a meeting app connected, going online also creates the meeting of the next class;
     * when that fails the period is online all the same and the answer says so.
     */
    @Transactional
    public Map<String, Object> set(UUID tenant, TenantPrincipal actor, UUID slot, boolean online) {
        Period period = period(tenant, slot);
        authorize(tenant, actor, period);
        requireUsable(period);
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("online", online);
        answer.put("connected", provider != null);
        if (period.online() == online) return answer;
        jdbc.update("UPDATE app.timetable_slot SET is_online=?,updated_by=? WHERE tenant_id=? AND timetable_slot_id=?",
                online, actor.userAccountId(), tenant, slot);
        if (!online) {
            jdbc.update("""
                    UPDATE app.meeting_link SET status='CANCELLED',updated_by=?
                     WHERE tenant_id=? AND timetable_slot_id=? AND status='CREATED' AND occurrence_date>=CURRENT_DATE
                    """, actor.userAccountId(), tenant, slot);
        } else if (provider != null && period.next() != null) {
            try {
                answer.put("meeting", create(tenant, actor, period, period.next()));
            } catch (BusinessRuleViolationException ex) {
                answer.put("problem", ex.getMessage());
            }
        }
        if (audit != null) {
            audit.record(new AuditEntry(AuditEventType.ONLINE_PERIOD_CHANGED, ACTION, "TIMETABLE_SLOT", slot, period.institution(),
                    Map.of("online", !online), Map.of("online", online), 1, "N", "SUCCESS"));
        }
        return answer;
    }

    /** Creates the meeting of one class in the connected app. */
    @Transactional
    public Map<String, Object> createMeeting(UUID tenant, TenantPrincipal actor, UUID slot, LocalDate day) {
        Period period = period(tenant, slot);
        authorize(tenant, actor, period);
        requireUsable(period);
        if (provider == null) {
            throw new BusinessRuleViolationException("MEETING_APP_NOT_CONNECTED", "No meeting app is connected yet. Type the meeting link instead.");
        }
        if (day.isBefore(period.today())) {
            throw new BusinessRuleViolationException("MEETING_DATE_PAST", "This day is over. Choose today or a later day.", "occurrenceDate");
        }
        timetable.requireClassDay(period.weekday(), day);
        return create(tenant, actor, period, day);
    }

    /**
     * The link of today's class, for the teacher of the period, today's substitute, and whoever may set online periods.
     * Students keep their own way in: the code of the class ({@link TimetableService#accessOnlineMeeting}).
     */
    public Map<String, Object> join(UUID tenant, TenantPrincipal actor, UUID slot) {
        Period period = period(tenant, slot);
        UUID user = actor.userAccountId();
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM app.student_profile WHERE tenant_id=? AND user_account_id=?)",
                Boolean.class, tenant, user))) {
            throw new BusinessRuleViolationException("MEETING_CODE_NEEDED", "Enter the code your teacher gave you for this class.");
        }
        boolean teaches = user.equals(period.teacherUser())
                || covers.forRegister(tenant, user, period.allocation(), null, period.today()) != null;
        if (!teaches) authorize(tenant, actor, period);
        if (!"PUBLISHED".equals(period.status()) || !period.online()) {
            throw new BusinessRuleViolationException("MEETING_NOT_ONLINE", "This class is not an online class now. Refresh the page.");
        }
        if (period.next() == null) {
            throw new BusinessRuleViolationException("MEETING_CLASS_OVER", "This class is no longer held.");
        }
        List<Map<String, Object>> links = jdbc.queryForList("""
                SELECT join_url,provider,occurrence_date FROM app.meeting_link
                 WHERE tenant_id=? AND timetable_slot_id=? AND status='CREATED' AND join_url IS NOT NULL AND occurrence_date=?
                """, tenant, slot, period.today());
        if (links.isEmpty()) {
            throw new BusinessRuleViolationException("MEETING_LINK_MISSING", period.next().equals(period.today())
                    ? "The link for today's class is not added yet. Ask the person who makes the timetable."
                    : "The link opens on the day of the class. The next class is on " + period.next().format(DAY) + ".");
        }
        return Map.of("meetingUrl", links.get(0).get("join_url"), "provider", links.get(0).get("provider"));
    }

    private Map<String, Object> create(UUID tenant, TenantPrincipal actor, Period period, LocalDate day) {
        MeetingProvider.Meeting meeting;
        try {
            meeting = provider.create(new MeetingProvider.OnlineClass(period.subject(), day, period.start(), period.end()));
        } catch (RuntimeException ex) {
            log.warn("Meeting app failed for period {}: {}", period.id(), ex.toString());
            throw new BusinessRuleViolationException("MEETING_APP_FAILED", "The meeting app did not answer. Try again, or type the meeting link instead.");
        }
        // The code of the students works until the end of the day of the class.
        Instant expires = jdbc.queryForObject("SELECT (?::date+1)::timestamptz", Timestamp.class, day).toInstant();
        Map<String, Object> answer = new LinkedHashMap<>(timetable.createMeetingLink(tenant, actor, period.institution(), period.id(), day,
                meeting.provider(), meeting.joinUrl(), meeting.externalId(), expires));
        answer.put("date", day);
        return answer;
    }

    private static void requireUsable(Period period) {
        if (!List.of("DRAFT", "PUBLISHED").contains(period.status())) {
            throw new BusinessRuleViolationException("TIMETABLE_SLOT_NOT_AVAILABLE", "This period was replaced by a newer timetable. Refresh the page.");
        }
    }

    private void authorize(UUID tenant, TenantPrincipal actor, Period period) {
        timetable.authorize(tenant, actor, ACTION, period.institution(), period.section() != null
                ? timetable.departmentForSection(tenant, period.institution(), period.section())
                : timetable.departmentForAllocation(tenant, period.institution(), period.allocation()));
    }

    /** next = the next day this period is held, today included; weekly offs (also 1st/3rd/5th or 2nd/4th) and holidays are skipped. */
    private Period period(UUID tenant, UUID slot) {
        return jdbc.query("""
                SELECT ts.*,su.subject_name,CURRENT_DATE AS today,
                       (SELECT min(d.day)::date
                          FROM generate_series(GREATEST(ts.valid_from,CURRENT_DATE)::timestamp,
                               LEAST(COALESCE(ts.valid_to,ay.end_date),GREATEST(ts.valid_from,CURRENT_DATE)+180)::timestamp,interval '1 day') d(day)
                         WHERE EXTRACT(ISODOW FROM d.day)=ts.day_of_week
                           AND app.fn_student_leave_school_days(ts.tenant_id,ts.institution_id,d.day::date,d.day::date)=1) AS next_day,
                       CASE WHEN st.status='ACTIVE' AND sp.employment_status='ACTIVE' THEN sp.user_account_id END AS teacher_user
                  FROM app.timetable_slot ts
                  JOIN app.academic_session ay ON ay.tenant_id=ts.tenant_id AND ay.academic_session_id=ts.academic_session_id
                  JOIN app.subject_allocation al ON al.tenant_id=ts.tenant_id AND al.subject_allocation_id=ts.subject_allocation_id
                  JOIN app.course_offering co ON co.tenant_id=al.tenant_id AND co.course_offering_id=al.course_offering_id
                  JOIN app.subject su ON su.tenant_id=co.tenant_id AND su.subject_id=co.subject_id
                  LEFT JOIN app.staff_assignment st ON st.tenant_id=al.tenant_id AND st.staff_assignment_id=al.staff_assignment_id
                  LEFT JOIN app.staff_profile sp ON sp.tenant_id=st.tenant_id AND sp.staff_profile_id=st.staff_profile_id
                 WHERE ts.tenant_id=? AND ts.timetable_slot_id=?
                """, (rs, i) -> new Period(slot, rs.getObject("institution_id", UUID.class), rs.getObject("subject_allocation_id", UUID.class),
                rs.getObject("section_id", UUID.class), rs.getString("status"), rs.getBoolean("is_online"), rs.getInt("day_of_week"),
                rs.getObject("start_time", LocalTime.class), rs.getObject("end_time", LocalTime.class),
                rs.getString("subject_name"), rs.getObject("teacher_user", UUID.class), rs.getObject("today", LocalDate.class),
                rs.getObject("next_day", LocalDate.class)), tenant, slot)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Timetable slot not found."));
    }
}
