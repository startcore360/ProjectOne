package com.edu360.api.payroll;

import static org.assertj.core.api.Assertions.assertThat;

import com.edu360.api.selfservice.StaffLeaveReadPort.UnpaidLeaveDays;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** UD-59: which off days of an unpaid leave lose pay, and in which month. 8 January 2027 is a Friday. */
class UnpaidOffDaysTest {
    private static final LocalDate FRIDAY = LocalDate.of(2027, 1, 8);
    private static final LocalDate SATURDAY = FRIDAY.plusDays(1), SUNDAY = FRIDAY.plusDays(2), MONDAY = FRIDAY.plusDays(3);
    private static final YearMonth JANUARY = YearMonth.of(2027, 1);
    private static final Predicate<LocalDate> ALWAYS = day -> true;

    @Test
    void aFullyUnpaidLeaveCutsBothOffDays() {
        check(leave("4", SATURDAY, SUNDAY), Set.of(FRIDAY, MONDAY), "2", "2");
    }

    @Test
    void aLeaveWithoutStoredOffDaysKeepsTodaysPay() {
        // The switch was off, or the request is older. "Count weekends" may still have counted 4 days.
        check(leave("2"), Set.of(FRIDAY, MONDAY), "2", "0");
        check(leave("4"), Set.of(FRIDAY, MONDAY), "2", "0");
    }

    @Test
    void aPartlyPaidLeaveNeverCutsMoreThanItsUnpaidDays() {
        check(leave("3.5", SATURDAY, SUNDAY), Set.of(FRIDAY, MONDAY), "2", "1.5");
        check(leave("3", SATURDAY, SUNDAY), Set.of(FRIDAY, MONDAY), "2", "1");
        check(leave("2", SATURDAY, SUNDAY), Set.of(FRIDAY, MONDAY), "2", "0");
        check(leave("0.5", SATURDAY, SUNDAY), Set.of(FRIDAY, MONDAY), "0.5", "0");
    }

    @Test
    void differentCalendarsNeverCutADayTwice() {
        // Payroll works on Saturday: it is a working day of the leave already, so only Sunday is left.
        check(leave("4", SATURDAY, SUNDAY), Set.of(FRIDAY, SATURDAY, MONDAY), "3", "1");
        check(leave("4", SATURDAY, SUNDAY), Set.of(FRIDAY, SATURDAY, SUNDAY, MONDAY), "4", "0");
        // Payroll has Monday off (made a holiday later): the off days are no longer between two leave days.
        check(leave("4", SATURDAY, SUNDAY), Set.of(FRIDAY), "1", "0");
        check(leave("4", SATURDAY, SUNDAY), Set.of(FRIDAY, SATURDAY), "2", "0");
        check(leave("4", SATURDAY, SUNDAY), Set.of(), "0", "0");
    }

    @Test
    void someoneWhoLeftOrJoinedDuringTheLeaveLosesNoOffDaysOutsideTheirWork() {
        UnpaidLeaveDays leave = leave("4", SATURDAY, SUNDAY);
        Set<LocalDate> working = Set.of(FRIDAY, MONDAY);
        assertThat(PayrollOrchestrationService.unpaidOffDays(leave, JANUARY, working, day -> !day.isAfter(SUNDAY))).isZero();
        assertThat(PayrollOrchestrationService.unpaidOffDays(leave, JANUARY, working, day -> !day.isBefore(SATURDAY))).isZero();
        assertThat(PayrollOrchestrationService.unpaidOffDays(leave, JANUARY, working, day -> !day.isAfter(MONDAY))).isEqualByComparingTo("2");
    }

    @Test
    void eachOffDayBelongsToOneMonthAndTheMonthsAddUp() {
        // Friday 30 October to Monday 2 November 2026: Saturday is in October, Sunday in November.
        LocalDate friday = LocalDate.of(2026, 10, 30), saturday = friday.plusDays(1), sunday = friday.plusDays(2), monday = friday.plusDays(3);
        Set<LocalDate> working = Set.of(friday, monday);
        YearMonth october = YearMonth.of(2026, 10), november = YearMonth.of(2026, 11);
        for (String unpaid : List.of("4", "3.5", "3", "2.5", "2", "1")) {
            UnpaidLeaveDays leave = new UnpaidLeaveDays(UUID.randomUUID(), friday, monday, new BigDecimal(unpaid), List.of(saturday, sunday));
            assertThat(lost(leave, october, working).add(lost(leave, november, working))).as(unpaid).isEqualByComparingTo(unpaid);
        }
        UnpaidLeaveDays full = new UnpaidLeaveDays(UUID.randomUUID(), friday, monday, new BigDecimal("4"), List.of(saturday, sunday));
        assertThat(lost(full, october, working)).isEqualByComparingTo("2");
        assertThat(lost(full, november, working)).isEqualByComparingTo("2");
        assertThat(lost(full, YearMonth.of(2026, 12), working)).isZero();
    }

    @Test
    void aLongLeaveOverThreeMonthsLosesExactlyItsUnpaidDays() {
        LocalDate from = LocalDate.of(2026, 10, 26), to = LocalDate.of(2026, 12, 4);
        List<LocalDate> all = from.datesUntil(to.plusDays(1)).toList();
        Set<LocalDate> working = all.stream().filter(day -> day.getDayOfWeek().getValue() < 6).collect(Collectors.toSet());
        List<LocalDate> off = all.stream().filter(day -> !working.contains(day)).toList();
        UnpaidLeaveDays leave = new UnpaidLeaveDays(UUID.randomUUID(), from, to, BigDecimal.valueOf(all.size()), off);
        // October 26 to 31, all of November, December 1 to 4.
        assertThat(lost(leave, YearMonth.of(2026, 10), working)).isEqualByComparingTo("6");
        assertThat(lost(leave, YearMonth.of(2026, 11), working)).isEqualByComparingTo("30");
        assertThat(lost(leave, YearMonth.of(2026, 12), working)).isEqualByComparingTo("4");
    }

    private static UnpaidLeaveDays leave(String unpaid, LocalDate... offDaysBetween) {
        return new UnpaidLeaveDays(UUID.randomUUID(), FRIDAY, MONDAY, new BigDecimal(unpaid), List.of(offDaysBetween));
    }

    private static BigDecimal lost(UnpaidLeaveDays leave, YearMonth month, Set<LocalDate> working) {
        return PayrollOrchestrationService.proratedUnpaidDays(leave, month, working)
                .add(PayrollOrchestrationService.unpaidOffDays(leave, month, working, ALWAYS));
    }

    private static void check(UnpaidLeaveDays leave, Set<LocalDate> working, String workingDaysCut, String offDaysCut) {
        assertThat(PayrollOrchestrationService.proratedUnpaidDays(leave, JANUARY, working)).isEqualByComparingTo(workingDaysCut);
        assertThat(PayrollOrchestrationService.unpaidOffDays(leave, JANUARY, working, ALWAYS)).isEqualByComparingTo(offDaysCut);
    }
}
