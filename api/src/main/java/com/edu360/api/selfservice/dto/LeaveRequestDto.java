package com.edu360.api.selfservice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

public record LeaveRequestDto(
        UUID leaveRequestId,
        UUID leaveTypeId,
        String unit,
        LocalDate startDate,
        LocalDate endDate,
        String reason,
        BigDecimal daysCounted,
        String processCode,
        String status,
        Instant createdAt,
        UUID approvalRequestId,
        BigDecimal lossOfPayDays,
        /** UX-05: the approver's remark when the request was rejected; null otherwise. */
        String rejectionRemark
) {
    public LeaveRequestDto(UUID leaveRequestId, UUID leaveTypeId, String unit, LocalDate startDate, LocalDate endDate,
            String reason, BigDecimal daysCounted, String processCode, String status, Instant createdAt,
            UUID approvalRequestId, BigDecimal lossOfPayDays) {
        this(leaveRequestId, leaveTypeId, unit, startDate, endDate, reason, daysCounted, processCode, status, createdAt,
                approvalRequestId, lossOfPayDays, null);
    }
}
