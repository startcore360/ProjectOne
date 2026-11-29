package com.edu360.api.selfservice.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record StaffLeavePolicyResponse(
        UUID policyId,
        UUID leaveTypeId,
        String leaveCode,
        String leaveName,
        String staffCategory,
        BigDecimal daysPerYear,
        BigDecimal daysPerMonth,
        int leaveYearStartMonth,
        BigDecimal carryForwardLimit,
        boolean encashmentAllowed,
        boolean canGoNegative,
        BigDecimal documentRequiredAfterDays,
        boolean halfDayAllowed,
        boolean countWeekends,
        boolean countHolidays,
        String plainLanguagePreview) {
}
