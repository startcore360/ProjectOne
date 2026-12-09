package com.edu360.api.institution.dto;

import java.time.LocalDate;
import java.util.UUID;

/** Response shape for a weekly-off rule (WEEKLY_OFF_SET read/write). */
public record WeeklyOffRuleResponse(
        UUID weeklyOffRuleId,
        UUID institutionId,
        Short dayOfWeek,
        String occurrence,
        String dayType,
        Short halfDayPeriods,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        /** Draft or published timetable periods this rule now rules out (an every-week off day, or periods after a
         *  half day's last one). They are kept, not deleted; the screen asks to move or remove them. */
        int periodsAffected) {

    public WeeklyOffRuleResponse(UUID weeklyOffRuleId, UUID institutionId, Short dayOfWeek, String occurrence,
            String dayType, Short halfDayPeriods, LocalDate effectiveFrom, LocalDate effectiveTo) {
        this(weeklyOffRuleId, institutionId, dayOfWeek, occurrence, dayType, halfDayPeriods, effectiveFrom, effectiveTo, 0);
    }
}
