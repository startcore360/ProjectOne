package com.edu360.api.selfservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.edu360.api.selfservice.StaffLeaveDays.Range;
import com.edu360.api.selfservice.StaffLeaveDays.WeeklyOff;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** How many days a staff leave request takes. January 2027 starts on a Friday. */
class StaffLeaveDaysTest {
    private static final LocalDate FRIDAY = LocalDate.of(2027, 1, 8);
    private static final LocalDate MONDAY = FRIDAY.plusDays(3);
    private static final LocalDate START = LocalDate.of(2026, 1, 1);
    private static final List<WeeklyOff> SUNDAY_ONLY = List.of(new WeeklyOff(7, "ALL", true, START, null));

    private static int days(LocalDate from, LocalDate to, List<WeeklyOff> rules, List<Range> holidays,
            boolean weekends, boolean holidayBox, boolean between) {
        return StaffLeaveDays.count(from, to, rules, holidays, weekends, holidayBox, between).days();
    }

    @Test
    void anInstitutionWithoutRulesKeepsSaturdayAndSundayOff() {
        assertThat(days(FRIDAY, MONDAY, List.of(), List.of(), false, false, false)).isEqualTo(2);
        assertThat(days(FRIDAY, MONDAY, List.of(), List.of(), true, false, false)).isEqualTo(4);
        assertThat(days(FRIDAY.plusDays(1), FRIDAY.plusDays(2), List.of(), List.of(), false, false, true)).isZero();
    }

    @Test
    void theInstitutionsOwnOffDaysReplaceTheWeekend() {
        assertThat(days(FRIDAY, MONDAY, SUNDAY_ONLY, List.of(), false, false, false)).isEqualTo(3);
        List<WeeklyOff> fridayOff = List.of(new WeeklyOff(5, "ALL", true, START, null));
        assertThat(days(FRIDAY, MONDAY, fridayOff, List.of(), false, false, false)).isEqualTo(3);
    }

    @Test
    void oddAndEvenSaturdaysFollowTheWeekOfTheMonth() {
        List<WeeklyOff> even = List.of(SUNDAY_ONLY.get(0), new WeeklyOff(6, "EVEN", true, START, null));
        List<WeeklyOff> odd = List.of(SUNDAY_ONLY.get(0), new WeeklyOff(6, "ODD", true, START, null));
        // 9 January is the second Saturday, 16 January the third.
        assertThat(days(FRIDAY, MONDAY, even, List.of(), false, false, false)).isEqualTo(2);
        assertThat(days(FRIDAY, MONDAY, odd, List.of(), false, false, false)).isEqualTo(3);
        assertThat(days(FRIDAY.plusWeeks(1), MONDAY.plusWeeks(1), even, List.of(), false, false, false)).isEqualTo(3);
        assertThat(days(FRIDAY.plusWeeks(1), MONDAY.plusWeeks(1), odd, List.of(), false, false, false)).isEqualTo(2);
    }

    /** ODD is the 1st, 3rd and 5th Saturday of the month, EVEN the 2nd and 4th. It is not the week number of the year. */
    @Test
    void theInBetweenRuleFollowsTheSaturdaysOfTheMonth() {
        for (boolean odd : new boolean[] {true, false}) {
            List<WeeklyOff> rules = List.of(SUNDAY_ONLY.get(0), new WeeklyOff(6, odd ? "ODD" : "EVEN", true, START, null));
            for (int saturday = 1; saturday <= 5; saturday++) {
                LocalDate date = LocalDate.of(2027, 1, 2).plusWeeks(saturday - 1L);
                boolean off = odd == (saturday % 2 == 1);
                assertThat(StaffLeaveDays.weeklyOff(date, rules)).as("Saturday " + saturday).isEqualTo(off);
                // Saturday to Monday: an off Saturday is the edge of the request, so only Monday counts.
                assertThat(days(date, date.plusDays(2), rules, List.of(), false, false, true)).isEqualTo(off ? 1 : 3);
                assertThat(days(date.minusDays(1), date.plusDays(2), rules, List.of(), false, false, false)).isEqualTo(off ? 2 : 3);
                assertThat(days(date.minusDays(1), date.plusDays(2), rules, List.of(), false, false, true)).isEqualTo(4);
            }
        }
    }

    @Test
    void aRuleCountsOnlyBetweenItsDates() {
        List<WeeklyOff> ended = List.of(new WeeklyOff(7, "ALL", true, START, LocalDate.of(2026, 12, 31)));
        assertThat(days(FRIDAY, MONDAY, ended, List.of(), false, false, false)).isEqualTo(2);
    }

    @Test
    void aHalfWorkingSaturdayIsAWorkingDay() {
        List<WeeklyOff> half = List.of(new WeeklyOff(6, "ALL", false, START, null));
        assertThat(days(FRIDAY, MONDAY, half, List.of(), false, false, false)).isEqualTo(3);
    }

    @Test
    void theInBetweenRuleCountsOffDaysOnlyBetweenTwoLeaveDays() {
        assertThat(days(FRIDAY, MONDAY, List.of(), List.of(), false, false, true)).isEqualTo(4);
        assertThat(days(FRIDAY, FRIDAY.plusDays(2), List.of(), List.of(), false, false, true)).isEqualTo(1);
        assertThat(days(FRIDAY.plusDays(1), MONDAY, List.of(), List.of(), false, false, true)).isEqualTo(1);
    }

    /** UD-59: the dates payroll may cut. Only with the rule on, only inside the request, whatever the two boxes say. */
    @Test
    void theOffDaysInBetweenAreKeptAsDates() {
        LocalDate saturday = FRIDAY.plusDays(1), sunday = FRIDAY.plusDays(2), tuesday = MONDAY.plusDays(1);
        List<Range> mondayHoliday = List.of(new Range(MONDAY, MONDAY));
        assertThat(between(FRIDAY, MONDAY, List.of(), List.of(), false, true)).containsExactly(saturday, sunday);
        assertThat(between(FRIDAY, MONDAY, List.of(), List.of(), true, true)).containsExactly(saturday, sunday);
        assertThat(between(FRIDAY, MONDAY, SUNDAY_ONLY, List.of(), false, true)).containsExactly(sunday);
        assertThat(between(FRIDAY, tuesday, List.of(), mondayHoliday, false, true)).containsExactly(saturday, sunday, MONDAY);
        assertThat(between(FRIDAY, MONDAY, List.of(), List.of(), true, false)).isEmpty();
        assertThat(between(FRIDAY, sunday, List.of(), List.of(), true, true)).isEmpty();
        assertThat(between(FRIDAY, FRIDAY, List.of(), List.of(), false, true)).isEmpty();
    }

    private static List<LocalDate> between(LocalDate from, LocalDate to, List<WeeklyOff> rules, List<Range> holidays,
            boolean bothBoxes, boolean rule) {
        return StaffLeaveDays.count(from, to, rules, holidays, bothBoxes, bothBoxes, rule).offDaysBetween();
    }

    @Test
    void theInBetweenRuleAddsToTheTwoBoxesButNeverCountsADayTwice() {
        List<Range> mondayHoliday = List.of(new Range(MONDAY, MONDAY));
        LocalDate tuesday = MONDAY.plusDays(1);
        assertThat(days(FRIDAY, tuesday, List.of(), mondayHoliday, false, false, false)).isEqualTo(2);
        assertThat(days(FRIDAY, tuesday, List.of(), mondayHoliday, true, false, false)).isEqualTo(4);
        assertThat(days(FRIDAY, tuesday, List.of(), mondayHoliday, false, true, false)).isEqualTo(3);
        for (boolean weekends : new boolean[] {false, true}) {
            for (boolean holidays : new boolean[] {false, true}) {
                assertThat(days(FRIDAY, tuesday, List.of(), mondayHoliday, weekends, holidays, true)).isEqualTo(5);
            }
        }
        // Off days at the end count only through their own box.
        assertThat(days(FRIDAY, MONDAY, List.of(), mondayHoliday, true, false, true)).isEqualTo(3);
        // A holiday on a Sunday needs both boxes, as before.
        List<Range> sundayHoliday = List.of(new Range(FRIDAY.plusDays(2), FRIDAY.plusDays(2)));
        assertThat(days(FRIDAY, MONDAY, List.of(), sundayHoliday, true, false, false)).isEqualTo(3);
        assertThat(days(FRIDAY, MONDAY, List.of(), sundayHoliday, true, true, false)).isEqualTo(4);
    }
}
