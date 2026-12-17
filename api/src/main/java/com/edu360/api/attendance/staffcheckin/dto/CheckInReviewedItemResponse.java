package com.edu360.api.attendance.staffcheckin.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One decided check-in (PRESENT / REJECTED through the approval engine) the caller decided or may
 * see under the inbox's own scope rules. {@code decidedAfterDayEnd} is true when the decision was
 * made after the check-in's institution-local day (it had become CHECK_IN_ONLY first).
 * {@code photoFileId} is null once the retention job purged the selfie ({@code photoPurged}).
 */
public record CheckInReviewedItemResponse(
        UUID staffAttendanceCheckinId,
        UUID approvalRequestId,
        UUID staffUserId,
        UUID institutionId,
        Instant capturedAt,
        LocalDate attendanceDate,
        BigDecimal distanceFromInstitutionM,
        BigDecimal gpsAccuracyMeters,
        BigDecimal livenessConfidence,
        String status,
        UUID photoFileId,
        boolean photoPurged,
        String deviceType,
        String staffDisplayName,
        String staffCode,
        String designation,
        String departmentName,
        Instant reviewedAt,
        UUID reviewedByUserId,
        String reviewedByDisplayName,
        boolean reviewedByMe,
        String reviewNote,
        boolean decidedAfterDayEnd
) {
}
