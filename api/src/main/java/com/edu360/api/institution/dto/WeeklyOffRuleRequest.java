package com.edu360.api.institution.dto;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;

/** Request body for POST /api/tenants/{tenantId}/weekly-off-rules (WEEKLY_OFF_SET). */
public record WeeklyOffRuleRequest(
        @NotNull UUID institutionId,
        @NotNull Short dayOfWeek,
        String occurrence,
        String dayType,
        Short halfDayPeriods,
        @NotNull LocalDate effectiveFrom,
        LocalDate effectiveTo) {

    /** Old callers that only know full days off. */
    public WeeklyOffRuleRequest(UUID institutionId, Short dayOfWeek, String occurrence, LocalDate effectiveFrom, LocalDate effectiveTo) {
        this(institutionId, dayOfWeek, occurrence, null, null, effectiveFrom, effectiveTo);
    }

    /** Callers that know the kind of day but not how many periods a half day holds. */
    public WeeklyOffRuleRequest(UUID institutionId, Short dayOfWeek, String occurrence, String dayType, LocalDate effectiveFrom, LocalDate effectiveTo) {
        this(institutionId, dayOfWeek, occurrence, dayType, null, effectiveFrom, effectiveTo);
    }
}
