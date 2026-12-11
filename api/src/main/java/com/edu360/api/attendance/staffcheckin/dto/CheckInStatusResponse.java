package com.edu360.api.attendance.staffcheckin.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The caller's own check-in. {@code attendanceDate} is the institution-local day the check-in counts
 * for; {@code today} is true when that day is today in the institution's own timezone (decided by
 * the server, so the browser clock never decides "already checked in today").
 * {@code photoPurged} is true once the retention job has deleted the selfie.
 */
public record CheckInStatusResponse(
        UUID staffAttendanceCheckinId,
        UUID institutionId,
        Instant capturedAt,
        BigDecimal distanceFromInstitutionM,
        BigDecimal gpsAccuracyMeters,
        BigDecimal livenessConfidence,
        String status,
        UUID approvalRequestId,
        Instant reviewedAt,
        String reviewNote,
        LocalDate attendanceDate,
        boolean today,
        boolean photoPurged
) {
}
