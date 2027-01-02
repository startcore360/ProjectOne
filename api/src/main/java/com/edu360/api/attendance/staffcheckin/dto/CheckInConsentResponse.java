package com.edu360.api.attendance.staffcheckin.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The caller's self-check-in consent at their check-in institution. {@code consented} is true only
 * for the server's current {@code consentTextVersion}. {@code retentionDays} / {@code timezone} /
 * {@code localDate} come from the institution's check-in settings and are null when check-in is not
 * set up there yet, so the consent text can state the real retention period.
 */
public record CheckInConsentResponse(
        String consentTextVersion,
        boolean consented,
        Instant consentedAt,
        UUID institutionId,
        Integer retentionDays,
        String timezone,
        LocalDate localDate
) {
}
