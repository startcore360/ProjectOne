package com.edu360.api.selfservice;

import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * WHAT: how many days one staff leave request takes. It is worked out once, when the request is made, and stored on
 * the request, so a later change of any setting never changes an older request.
 *
 * WHICH DAYS ARE OFF (NB-21): the institution's weekly off rules (app.weekly_off_rule: day, every / odd / even week,
 * start and end date; the same rules the student calendar uses) and the holidays of the calendar. An institution with
 * no full-day-off rule on that date keeps Saturday and Sunday off, as before, except a weekday it marked as a half
 * working day.
 *
 * WHICH DAYS COUNT:
 *   1. every working day;
 *   2. "Count weekends" on the leave type's policy: also every weekly off day of the request, even at its start or end;
 *   3. "Count holidays": also every holiday of the request. A day that is both needs both boxes, as before;
 *   4. the institution's rule "count the off days in between" (UD-53): also every off day after the first and before the
 *      last WORKING day of the request. It only adds days that 2 and 3 did not count, never the off days at the start
 *      or end, and it never counts a day twice. With both boxes on it changes nothing.
 * Example, Friday to Monday with Saturday and Sunday off: 2 days; with rule 4 on: 4 days. Friday to Sunday: 1 day
 * either way, because Monday is not in the request.
 *
 * The off days that rule 4 covers are kept on the request too (off_days_between). Payroll cuts pay for them when they are
 * unpaid (UD-59). They are kept as dates, so each one belongs to one month and payroll never has to guess them.
 */
final class StaffLeaveDays {
    record WeeklyOff(int dayOfWeek, String occurrence, boolean fullDay, LocalDate from, LocalDate to) {
        boolean covers(LocalDate date) {
            return !date.isBefore(from) && (to == null || !date.isAfter(to));
        }

        boolean falls(LocalDate date) {
            if (!covers(date) || date.getDayOfWeek().getValue() != dayOfWeek) return false;
            boolean oddWeek = ((date.getDayOfMonth() - 1) / 7 + 1) % 2 == 1;
            return "ALL".equals(occurrence) || ("ODD".equals(occurrence) ? oddWeek : !oddWeek);
        }
    }

    record Range(LocalDate from, LocalDate to) {
        boolean contains(LocalDate date) { return !date.isBefore(from) && !date.isAfter(to); }
    }

    /** The days a request takes, and the off days between its first and last working day that rule 4 covers. */
    record Counted(int days, List<LocalDate> offDaysBetween) {}

    private StaffLeaveDays() {}

    static Counted count(JdbcTemplate jdbc, UUID tenantId, UUID institutionId, LocalDate start, LocalDate end,
            boolean countWeekends, boolean countHolidays) {
        List<Range> holidays = jdbc.query("""
                SELECT start_date,end_date FROM app.academic_calendar_event
                 WHERE tenant_id=? AND (institution_id=? OR (institution_id IS NULL AND source_level='UNIVERSITY'))
                   AND event_type IN ('LOCAL_HOLIDAY','UNIVERSITY_HOLIDAY')
                   AND start_date<=? AND end_date>=?
                """, (rs, row) -> new Range(rs.getDate(1).toLocalDate(), rs.getDate(2).toLocalDate()),
                tenantId, institutionId, Date.valueOf(end), Date.valueOf(start));
        List<WeeklyOff> rules = jdbc.query("""
                SELECT day_of_week,occurrence,day_type,effective_from,effective_to FROM app.weekly_off_rule
                 WHERE tenant_id=? AND institution_id=? AND effective_from<=?
                   AND (effective_to IS NULL OR effective_to>=?)
                """, (rs, row) -> new WeeklyOff(rs.getInt("day_of_week"), rs.getString("occurrence"),
                    "OFF".equals(rs.getString("day_type")), rs.getDate("effective_from").toLocalDate(),
                    rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate()),
                tenantId, institutionId, Date.valueOf(end), Date.valueOf(start));
        List<Boolean> between = jdbc.query(
                "SELECT count_days_between FROM app.staff_leave_rule WHERE tenant_id=? AND institution_id=?",
                (rs, row) -> rs.getBoolean(1), tenantId, institutionId);
        return count(start, end, rules, holidays, countWeekends, countHolidays,
                !between.isEmpty() && Boolean.TRUE.equals(between.get(0)));
    }

    static Counted count(LocalDate start, LocalDate end, List<WeeklyOff> rules, List<Range> holidays,
            boolean countWeekends, boolean countHolidays, boolean countDaysBetween) {
        LocalDate firstWorking = null;
        LocalDate lastWorking = null;
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            if (!weeklyOff(date, rules) && !holiday(date, holidays)) {
                if (firstWorking == null) firstWorking = date;
                lastWorking = date;
            }
        }
        int days = 0;
        List<LocalDate> offDaysBetween = new ArrayList<>();
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            boolean weeklyOff = weeklyOff(date, rules);
            boolean holiday = holiday(date, holidays);
            boolean counted = (countWeekends || !weeklyOff) && (countHolidays || !holiday);
            boolean inBetween = countDaysBetween && firstWorking != null
                    && date.isAfter(firstWorking) && date.isBefore(lastWorking);
            if (counted || inBetween) days++;
            if (inBetween && (weeklyOff || holiday)) offDaysBetween.add(date);
        }
        return new Counted(days, List.copyOf(offDaysBetween));
    }

    static boolean weeklyOff(LocalDate date, List<WeeklyOff> rules) {
        boolean hasOwnRule = rules.stream().anyMatch(rule -> rule.fullDay() && rule.covers(date));
        if (hasOwnRule) return rules.stream().anyMatch(rule -> rule.fullDay() && rule.falls(date));
        boolean weekend = date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
        return weekend && rules.stream().noneMatch(rule -> !rule.fullDay() && rule.falls(date));
    }

    private static boolean holiday(LocalDate date, List<Range> holidays) {
        return holidays.stream().anyMatch(range -> range.contains(date));
    }
}
