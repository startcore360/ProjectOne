package com.edu360.api.studentleave.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One student leave request as the student or parent sees it. */
public record StudentLeaveResponse(
        UUID leaveRequestId,
        UUID studentId,
        String studentName,
        String sectionLabel,
        LocalDate fromDate,
        LocalDate toDate,
        String unit,
        BigDecimal days,
        String reason,
        String status,
        String currentStepLabel,
        String decisionRemark,
        Instant createdAt) {
}
