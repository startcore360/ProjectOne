package com.edu360.api.selfservice.dto;

import java.math.BigDecimal;

public record LeaveCarryForwardPreviewResponse(
        int staffCount,
        BigDecimal carryForwardDays,
        BigDecimal daysForfeited,
        int sourceLeaveYear,
        int targetLeaveYear,
        String message) {
}
