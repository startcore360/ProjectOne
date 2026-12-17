package com.edu360.api.attendance;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

class StaffAttendanceEndOfDayJobTest {
    private static final LocalDate DAY = LocalDate.of(2026, 11, 30);
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final StaffAttendancePolicyService.Policy POLICY =
            new StaffAttendancePolicyService.Policy(5,10,180,360,List.of(7),true,
                    LocalDate.of(2026,11,7),LocalTime.of(8,0),LocalTime.of(16,0),"Asia/Kolkata");
    private static final Instant SHIFT_END = DAY.atTime(16,0).atZone(ZONE).toInstant();

    @Test
    void noCheckInIsNotAbsentBeforeLocalShiftEndAndIsAbsentAfter() {
        assertThat(StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,
                SHIFT_END.minusSeconds(1),ZONE,null,false,false,false)).isEmpty();
        assertThat(StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,
                SHIFT_END,ZONE,null,false,false,false)).contains(
                    new StaffAttendanceEndOfDayJob.FinalizedDay("ABSENT",0));
    }

    @Test
    void holidayWeeklyOffAndApprovedLeavePrecedenceIsStable() {
        assertThat(StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,
                SHIFT_END,ZONE,null,true,true,true).orElseThrow().status()).isEqualTo("HOLIDAY");
        assertThat(StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,
                SHIFT_END,ZONE,null,false,true,true).orElseThrow().status()).isEqualTo("WEEKLY_OFF");
        assertThat(StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,
                SHIFT_END,ZONE,null,false,false,true).orElseThrow().status()).isEqualTo("ON_LEAVE");
    }

    @Test
    void holidayWeeklyOffAndLeaveCanBeMaterializedBeforeShiftEnd() {
        Instant beforeShiftEnd = SHIFT_END.minusSeconds(3600);
        assertThat(StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,beforeShiftEnd,ZONE,
                null,true,false,false).orElseThrow().status()).isEqualTo("HOLIDAY");
        assertThat(StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,beforeShiftEnd,ZONE,
                null,false,true,false).orElseThrow().status()).isEqualTo("WEEKLY_OFF");
        assertThat(StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,beforeShiftEnd,ZONE,
                null,false,false,true).orElseThrow().status()).isEqualTo("ON_LEAVE");
    }

    @Test
    void halfDayAndFullDayMinuteBoundariesAreExact() {
        Instant atHalfDayBoundary = DAY.atTime(13,0).atZone(ZONE).toInstant();
        Instant belowHalfDayBoundary = DAY.atTime(13,1).atZone(ZONE).toInstant();
        assertThat(StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,SHIFT_END,ZONE,
                atHalfDayBoundary,false,false,false).orElseThrow().status()).isEqualTo("HALF_DAY");
        assertThat(StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,SHIFT_END,ZONE,
                belowHalfDayBoundary,false,false,false).orElseThrow().status()).isEqualTo("ABSENT");

        Instant atFullDayBoundary = DAY.atTime(10,0).atZone(ZONE).toInstant();
        Instant belowFullDayBoundary = DAY.atTime(10,1).atZone(ZONE).toInstant();
        assertThat(StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,SHIFT_END,ZONE,
                atFullDayBoundary,false,false,false).orElseThrow().status()).isEqualTo("LATE"); // 360 min = full day, but 10:00 is past the 08:15 late limit
        assertThat(StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,SHIFT_END,ZONE,
                belowFullDayBoundary,false,false,false).orElseThrow().status()).isEqualTo("HALF_DAY");
    }

    @Test
    void repeatedPastDateCalculationProducesTheSameFinalResult() {
        Instant pastDayEnd = SHIFT_END;
        Instant priorCheckIn = DAY.atTime(8,20).atZone(ZONE).toInstant();
        var first = StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,pastDayEnd,ZONE,
                priorCheckIn,false,false,false);
        var retry = StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,pastDayEnd,ZONE,
                priorCheckIn,false,false,false);
        assertThat(retry).isEqualTo(first);
    }

    @Test
    void lateBoundaryAndAlternateSaturdayRuleAreDeterministic() {
        Instant exactLateBoundary = DAY.atTime(8,15).atZone(ZONE).toInstant();
        Instant afterLateBoundary = DAY.atTime(8,16).atZone(ZONE).toInstant();
        assertThat(StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,SHIFT_END,ZONE,
                exactLateBoundary,false,false,false).orElseThrow().status()).isEqualTo("PRESENT");
        assertThat(StaffAttendanceEndOfDayJob.calculateFinalStatus(POLICY,DAY,SHIFT_END,ZONE,
                afterLateBoundary,false,false,false).orElseThrow().status()).isEqualTo("LATE");

        assertThat(StaffDailyAttendanceService.isWeeklyOff(List.of(7),true,
                LocalDate.of(2026,11,7),LocalDate.of(2026,11,14))).isTrue();
        assertThat(StaffDailyAttendanceService.isWeeklyOff(List.of(7),true,
                LocalDate.of(2026,11,7),LocalDate.of(2026,11,21))).isFalse();
    }
}
