package com.edu360.api.attendance;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

/** Pure rule evaluator shared by check-out and the end-of-day materializer. */
public final class StaffAttendanceStatusCalculator {
    private StaffAttendanceStatusCalculator() {}

    public enum Status { PRESENT, LATE, HALF_DAY, ON_LEAVE, ABSENT, HOLIDAY, WEEKLY_OFF }

    public record Rules(int graceMinutes, int lateAfterMinutes, int halfDayMinutes,
            int minimumFullDayMinutes) {
        public Rules {
            if (graceMinutes < 0 || lateAfterMinutes < 0 || halfDayMinutes < 1
                    || minimumFullDayMinutes < halfDayMinutes) {
                throw new IllegalArgumentException("Attendance minute rules are invalid.");
            }
        }
    }

    public static Optional<Status> calculate(LocalDateTime now, LocalDateTime shiftStart,
            LocalDateTime shiftEnd, LocalDateTime checkIn, LocalDateTime checkOut,
            boolean holiday, boolean weeklyOff, boolean approvedLeave, Rules rules) {
        if (shiftStart == null || shiftEnd == null || now == null || rules == null
                || !shiftEnd.isAfter(shiftStart)) {
            throw new IllegalArgumentException("A valid school-day shift is required.");
        }
        if (holiday) return Optional.of(Status.HOLIDAY);
        if (weeklyOff) return Optional.of(Status.WEEKLY_OFF);
        if (approvedLeave) return Optional.of(Status.ON_LEAVE);
        if (checkIn == null) {
            return now.isBefore(shiftEnd) ? Optional.empty() : Optional.of(Status.ABSENT);
        }
        if (checkIn.isBefore(shiftStart.minusHours(12)) || checkIn.isAfter(now)
                || (checkOut != null && (checkOut.isBefore(checkIn) || checkOut.isAfter(now)))) {
            throw new IllegalArgumentException("Check-in or check-out time is invalid.");
        }
        LocalDateTime effectiveEnd = checkOut != null ? checkOut
                : (now.isBefore(shiftEnd) ? now : shiftEnd);
        long workedMinutes = Math.max(0, Duration.between(checkIn, effectiveEnd).toMinutes());
        if (workedMinutes < rules.halfDayMinutes()) return Optional.of(Status.ABSENT);
        if (workedMinutes < rules.minimumFullDayMinutes()) return Optional.of(Status.HALF_DAY);
        LocalDateTime lateBoundary = shiftStart.plusMinutes(
                (long) rules.graceMinutes() + rules.lateAfterMinutes());
        return Optional.of(checkIn.isAfter(lateBoundary) ? Status.LATE : Status.PRESENT);
    }
}
