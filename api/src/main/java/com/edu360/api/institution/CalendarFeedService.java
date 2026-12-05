package com.edu360.api.institution;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.institution.dto.WeeklyOffRuleResponse;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;

/**
 * WHAT: one read-only view of everything dated at a school: holidays and events, exams, and assignment due dates. The calendar screen draws it as one month view.
 * HOW: three small queries over a date range, merged and sorted. Holidays and events are the stored calendar rows
 * (the school's own and any university-wide ones). Exams and assignments are NOT copied into the calendar: they are
 * read from their own tables, so a change to an exam or an assignment shows here at once and nothing is entered twice.
 * WHY: people look for "what is happening on this day" in one place.
 * WHO: every signed-in person of the school may SEE the calendar (holidays, events, terms, exams, the weekly
 * pattern). Seeing needs no special permission, and the database row rules still keep each person inside their own
 * institution. Assignment due dates are shown in full only to people who manage the calendar; everyone else sees
 * only the assignments they set themselves. CHANGING anything still needs CALENDAR_LOCAL_SET (events) or
 * WEEKLY_OFF_SET (weekly pattern); the response says which of those the caller holds so the screen can hide buttons.
 */
@Service
public class CalendarFeedService {

    /** Longest range one call may ask for, so a request cannot read a whole database. */
    static final int MAX_DAYS = 400;

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final WeeklyOffRuleRepository weeklyOffRules;

    public CalendarFeedService(JdbcTemplate jdbc, PermissionEvaluatorService permissions, WeeklyOffRuleRepository weeklyOffRules) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.weeklyOffRules = weeklyOffRules;
    }

    /** What the screen draws: the dated items, the weekly pattern, and what this person may change. */
    public record CalendarFeed(boolean canEditEvents, boolean canEditWeek, List<FeedItem> items, List<WeeklyOffRuleResponse> weeklyOff) {}

    /**
     * One dated thing. kind is HOLIDAY, EVENT, TERM, EXAM or TASK. sourceId is the row it came from.
     * editable is true only for the school's own holidays and events (the only rows this screen may change).
     */
    public record FeedItem(String kind, String title, LocalDate startDate, LocalDate endDate, String sourceId,
                           boolean editable, String eventType, String detail) {}

    @Transactional(readOnly = true)
    public CalendarFeed feed(RbacPrincipal principal, UUID institutionId, LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("to must not be before from.");
        }
        if (from.plusDays(MAX_DAYS).isBefore(to)) {
            throw new IllegalArgumentException("Ask for at most " + MAX_DAYS + " days at a time.");
        }
        boolean canEditEvents = permissions.can(principal, "CALENDAR_LOCAL_SET", RbacScope.institution(institutionId), RbacTarget.NONE).allowed();
        boolean canEditWeek = permissions.can(principal, "WEEKLY_OFF_SET", RbacScope.institution(institutionId), RbacTarget.NONE).allowed();
        UUID tenant = principal.tenantId();
        List<FeedItem> items = new ArrayList<>();

        jdbc.query("""
                SELECT academic_calendar_event_id, source_level, event_type, title, start_date, end_date
                  FROM app.academic_calendar_event
                 WHERE tenant_id=? AND (institution_id=? OR institution_id IS NULL)
                   AND start_date<=? AND end_date>=?
                """, rs -> {
            String type = rs.getString("event_type");
            String kind = type.endsWith("HOLIDAY") ? "HOLIDAY" : "SEMESTER_DATES".equals(type) ? "TERM" : "EXAM_DAY".equals(type) ? "EXAM" : "EVENT";
            boolean local = "INSTITUTION".equals(rs.getString("source_level"));
            items.add(new FeedItem(kind, rs.getString("title"), rs.getObject("start_date", LocalDate.class),
                    rs.getObject("end_date", LocalDate.class), rs.getString("academic_calendar_event_id"), local && canEditEvents, type,
                    local ? null : "Set by the university"));
        }, tenant, institutionId, to, from);

        jdbc.query("""
                SELECT exam_id, exam_name, start_date, end_date, status
                  FROM app.exam
                 WHERE tenant_id=? AND institution_id=? AND status<>'CANCELLED'
                   AND start_date<=? AND end_date>=?
                """, rs -> {
            items.add(new FeedItem("EXAM", rs.getString("exam_name"), rs.getObject("start_date", LocalDate.class),
                    rs.getObject("end_date", LocalDate.class), rs.getString("exam_id"), false, "EXAM",
                    "DRAFT".equals(rs.getString("status")) ? "Not final yet" : null));
        }, tenant, institutionId, to, from);

        jdbc.query("""
                SELECT a.assignment_id, a.title, (a.due_at AT TIME ZONE 'UTC')::date AS due_day
                  FROM app.assignment a
                 WHERE a.tenant_id=? AND a.institution_id=? AND a.status='PUBLISHED'
                   AND (a.due_at AT TIME ZONE 'UTC')::date BETWEEN ? AND ?
                   AND (? OR a.teacher_user_id = ?)
                """, rs -> {
            LocalDate day = rs.getObject("due_day", LocalDate.class);
            items.add(new FeedItem("TASK", rs.getString("title"), day, day, rs.getString("assignment_id"), false,
                    "ASSIGNMENT", "Assignment due"));
        }, tenant, institutionId, from, to, canEditEvents, principal.userAccountId());

        items.sort(Comparator.comparing(FeedItem::startDate).thenComparing(FeedItem::title));
        List<WeeklyOffRuleResponse> pattern = weeklyOffRules
                .findByTenantIdAndInstitutionIdOrderByDayOfWeekAsc(tenant, institutionId).stream()
                .map(rule -> new WeeklyOffRuleResponse(rule.getWeeklyOffRuleId(), rule.getInstitutionId(), rule.getDayOfWeek(),
                        rule.getOccurrence(), rule.getDayType(), rule.getHalfDayPeriods(), rule.getEffectiveFrom(), rule.getEffectiveTo()))
                .toList();
        return new CalendarFeed(canEditEvents, canEditWeek, items, pattern);
    }
}
