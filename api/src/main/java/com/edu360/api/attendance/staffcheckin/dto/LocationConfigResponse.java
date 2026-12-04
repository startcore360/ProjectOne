package com.edu360.api.attendance.staffcheckin.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * {@code blockedReviewCount}: check-ins at this institution whose review is BLOCKED because no
 * approver is set for the Principal (approverForPrincipalRole); they start as soon as one is saved.
 */
public record LocationConfigResponse(
        UUID institutionAttendanceLocationId,
        UUID institutionId,
        BigDecimal latitude,
        BigDecimal longitude,
        Integer radiusMeters,
        Integer gpsAccuracyThresholdMeters,
        String timezone,
        Integer retentionDays,
        String approverForPrincipalRole,
        Integer rowVersion,
        int blockedReviewCount,
        String addressText
) {
}
