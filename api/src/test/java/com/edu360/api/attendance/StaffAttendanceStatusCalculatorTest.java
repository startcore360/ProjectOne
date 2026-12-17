package com.edu360.api.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class StaffAttendanceStatusCalculatorTest {
    private static final LocalDateTime START = LocalDateTime.of(2026, 11, 30, 8, 0);
    private static final LocalDateTime END = LocalDateTime.of(2026, 11, 30, 16, 0);
    private static final StaffAttendanceStatusCalculator.Rules RULES =
            new StaffAttendanceStatusCalculator.Rules(10, 5, 180, 360);

    @Test
    void approvedLeaveNeverBecomesAbsentEvenAfterShiftEnd() {
        assertThat(StaffAttendanceStatusCalculator.calculate(END.plusMinutes(1), START, END,
                null, null, false, false, true, RULES))
                .contains(StaffAttendanceStatusCalculator.Status.ON_LEAVE);
    }

    @Test
    void noCheckInIsNotAbsentBeforeShiftEndAndIsAbsentAtShiftEnd() {
        assertThat(StaffAttendanceStatusCalculator.calculate(END.minusSeconds(1), START, END,
                null, null, false, false, false, RULES)).isEmpty();
        assertThat(StaffAttendanceStatusCalculator.calculate(END, START, END,
                null, null, false, false, false, RULES))
                .contains(StaffAttendanceStatusCalculator.Status.ABSENT);
    }

    @Test
    void holidayAndWeeklyOffTakePrecedenceOverMissingCheckIn() {
        assertThat(StaffAttendanceStatusCalculator.calculate(END, START, END,
                null, null, true, false, false, RULES))
                .contains(StaffAttendanceStatusCalculator.Status.HOLIDAY);
        assertThat(StaffAttendanceStatusCalculator.calculate(END, START, END,
                null, null, false, true, false, RULES))
                .contains(StaffAttendanceStatusCalculator.Status.WEEKLY_OFF);
    }

    @Test
    void lateBoundaryIsInclusiveAndOneMinuteAfterIsLate() {
        LocalDateTime boundary = START.plusMinutes(15);
        assertThat(StaffAttendanceStatusCalculator.calculate(END, START, END,
                boundary, END, false, false, false, RULES))
                .contains(StaffAttendanceStatusCalculator.Status.PRESENT);
        assertThat(StaffAttendanceStatusCalculator.calculate(END, START, END,
                boundary.plusMinutes(1), END, false, false, false, RULES))
                .contains(StaffAttendanceStatusCalculator.Status.LATE);
    }

    @Test
    void belowHalfDayMinimumIsAbsentAndBelowFullDayMinimumIsHalfDay() {
        assertThat(StaffAttendanceStatusCalculator.calculate(END, START, END,
                START, START.plusMinutes(179), false, false, false, RULES))
                .contains(StaffAttendanceStatusCalculator.Status.ABSENT);
        assertThat(StaffAttendanceStatusCalculator.calculate(END, START, END,
                START, START.plusMinutes(180), false, false, false, RULES))
                .contains(StaffAttendanceStatusCalculator.Status.HALF_DAY);
        assertThat(StaffAttendanceStatusCalculator.calculate(END, START, END,
                START, START.plusMinutes(359), false, false, false, RULES))
                .contains(StaffAttendanceStatusCalculator.Status.HALF_DAY);
        assertThat(StaffAttendanceStatusCalculator.calculate(END, START, END,
                START, START.plusMinutes(360), false, false, false, RULES))
                .contains(StaffAttendanceStatusCalculator.Status.PRESENT);
    }

    @Test
    void repeatedEvaluationIsDeterministicAndRejectsInvalidRules() {
        Optional<StaffAttendanceStatusCalculator.Status> first =
                StaffAttendanceStatusCalculator.calculate(END, START, END, START, END,
                        false, false, false, RULES);
        Optional<StaffAttendanceStatusCalculator.Status> retry =
                StaffAttendanceStatusCalculator.calculate(END, START, END, START, END,
                        false, false, false, RULES);
        assertThat(retry).isEqualTo(first);
        assertThatThrownBy(() -> new StaffAttendanceStatusCalculator.Rules(0, 0, 240, 180))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
