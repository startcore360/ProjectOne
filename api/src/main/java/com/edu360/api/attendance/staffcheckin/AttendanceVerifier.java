package com.edu360.api.attendance.staffcheckin;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Verification boundary for staff attendance; GPS/photo is the current adapter, other methods may be added later. */
public interface AttendanceVerifier {
    VerificationResult verify(VerificationRequest request);

    record VerificationRequest(UUID tenantId, UUID institutionId, UUID staffUserId,
            BigDecimal latitude, BigDecimal longitude, BigDecimal gpsAccuracyMeters,
            UUID photoFileId, List<byte[]> livenessFrames) {}

    record VerificationResult(boolean accepted, boolean provisional, String reasonCode,
            String userMessage, BigDecimal distanceMeters, BigDecimal confidence) {}
}
