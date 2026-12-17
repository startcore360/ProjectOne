package com.edu360.api.attendance.staffcheckin.dto;

/** The consent text version the person was shown and agreed to; it must be the server's current one. */
public record CheckInConsentRequest(String consentTextVersion) {
}
