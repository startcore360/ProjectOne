package com.edu360.api.attendance.staffcheckin.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One check-in waiting on the caller. {@code photoFileId} is downloaded through the files feature,
 * which re-checks that the caller may see it (owner, routed approver or review holder) and audits a
 * non-owner view. Staff details come from StaffCheckinStaffDirectory (one batched query per page)
 * and may be null when the staff profile has no such data. {@code latitude}/{@code longitude} are the
 * captured position, shown only to whoever may decide this check-in.
 */
public record CheckInInboxItemResponse(
        UUID staffAttendanceCheckinId,
        UUID approvalRequestId,
        UUID staffUserId,
        UUID institutionId,
        Instant capturedAt,
        BigDecimal distanceFromInstitutionM,
        BigDecimal gpsAccuracyMeters,
        BigDecimal livenessConfidence,
        String status,
        UUID photoFileId,
        String deviceType,
        String staffDisplayName,
        String staffCode,
        String designation,
        String departmentName,
        LocalDate attendanceDate,
        BigDecimal latitude,
        BigDecimal longitude
) {
}
