package com.edu360.api.selfservice.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record StaffLeavePolicyRequest(
        UUID leaveTypeId,
        String staffCategory,
        BigDecimal daysPerYear,
        BigDecimal daysPerMonth,
        Integer leaveYearStartMonth,
        BigDecimal carryForwardLimit,
        boolean encashmentAllowed,
        boolean canGoNegative,
        BigDecimal documentRequiredAfterDays,
        boolean halfDayAllowed,
        boolean countWeekends,
        boolean countHolidays) {
}
