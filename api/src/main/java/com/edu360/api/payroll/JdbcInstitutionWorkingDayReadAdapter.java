package com.edu360.api.payroll;

import java.sql.Array;
import java.sql.Date;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.attendance.AcademicCalendarReadPort;

/** Uses C13 institution attendance rules and the canonical C2/C13 academic calendar. */
@Repository
public class JdbcInstitutionWorkingDayReadAdapter implements InstitutionWorkingDayReadPort {
    private final JdbcTemplate jdbc;
    private final AcademicCalendarReadPort calendar;

    public JdbcInstitutionWorkingDayReadAdapter(JdbcTemplate jdbc, AcademicCalendarReadPort calendar) {
        this.jdbc = jdbc;
        this.calendar = calendar;
    }

    @Override
    @Transactional(readOnly = true)
    public Set<java.time.LocalDate> workingDays(UUID tenantId, UUID institutionId,
            UUID staffUserId, java.time.YearMonth month) {
        List<Rule> rules = jdbc.query("""
                SELECT effective_from,effective_to,weekly_off_days,alternate_saturday_off,
                       alternate_saturday_anchor
                  FROM app.staff_attendance_rule
                 WHERE tenant_id=? AND institution_id=? AND effective_from<=?
                   AND (effective_to IS NULL OR effective_to>=?)
                 ORDER BY effective_from
                """, (rs, row) -> {
                    Array sqlDays = rs.getArray("weekly_off_days");
                    Object raw = sqlDays == null ? null : sqlDays.getArray();
                    List<Integer> offDays = raw == null ? List.of(7)
                            : Arrays.stream((Object[]) raw).map(v -> ((Number) v).intValue()).toList();
                    Date anchor = rs.getDate("alternate_saturday_anchor");
                    return new Rule(rs.getDate("effective_from").toLocalDate(),
                            rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate(),
                            offDays, rs.getBoolean("alternate_saturday_off"),
                            anchor == null ? null : anchor.toLocalDate());
                }, tenantId, institutionId, Date.valueOf(month.atEndOfMonth()), Date.valueOf(month.atDay(1)));

        return month.atDay(1).datesUntil(month.plusMonths(1).atDay(1))
                .filter(day -> {
                    Rule rule = rules.stream().filter(r -> !day.isBefore(r.effectiveFrom())
                            && (r.effectiveTo() == null || !day.isAfter(r.effectiveTo())))
                            .reduce((first, second) -> second).orElse(Rule.defaults());
                    return !isWeeklyOff(rule, day) && !calendar.isHoliday(tenantId, institutionId, day);
                }).collect(Collectors.toUnmodifiableSet());
    }

    private static boolean isWeeklyOff(Rule rule, java.time.LocalDate day) {
        int isoDay = day.getDayOfWeek().getValue();
        if (rule.weeklyOffDays().contains(isoDay)) return true;
        return rule.alternateSaturdayOff() && isoDay == 6 && rule.alternateSaturdayAnchor() != null
                && Math.floorMod((int) java.time.temporal.ChronoUnit.DAYS.between(
                        rule.alternateSaturdayAnchor(), day) / 7, 2) == 1;
    }

    private record Rule(java.time.LocalDate effectiveFrom, java.time.LocalDate effectiveTo,
            List<Integer> weeklyOffDays, boolean alternateSaturdayOff,
            java.time.LocalDate alternateSaturdayAnchor) {
        static Rule defaults() { return new Rule(java.time.LocalDate.MIN, null, List.of(7), false, null); }
    }
}
