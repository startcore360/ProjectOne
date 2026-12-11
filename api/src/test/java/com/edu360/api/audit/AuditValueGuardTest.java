package com.edu360.api.audit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;

import org.junit.jupiter.api.Test;

/** F2/R-7b: dates and institution codes are allowed in audit values; real contact details are still refused. */
class AuditValueGuardTest {
    @Test
    void studentCodeAndDatesAreAllowed() {
        assertDoesNotThrow(() -> AuditLogService.validateSafeValues(Map.of("student_code", "2026-000123")));
        assertDoesNotThrow(() -> AuditLogService.validateSafeValues(Map.of("admission_date", "2026-04-01")));
        assertDoesNotThrow(() -> AuditLogService.validateSafeValues(Map.of("staff_code", "ABC/2026/0042")));
        assertDoesNotThrow(() -> AuditLogService.validateSafeValues(Map.of("recorded_at", "2026-12-02T10:15:30Z")));
    }

    @Test
    void phoneNumbersEmailsAndLinksAreStillRefused() {
        assertThrows(IllegalArgumentException.class, () -> AuditLogService.validateSafeValues(Map.of("note", "+91 98765 43210")));
        assertThrows(IllegalArgumentException.class, () -> AuditLogService.validateSafeValues(Map.of("note", "9876543210")));
        assertThrows(IllegalArgumentException.class, () -> AuditLogService.validateSafeValues(Map.of("note", "a.b@school.org")));
        assertThrows(IllegalArgumentException.class, () -> AuditLogService.validateSafeValues(Map.of("note", "https://x.example")));
        assertThrows(IllegalArgumentException.class, () -> AuditLogService.validateSafeValues(Map.of("student_code", "+919876543210")));
        assertThrows(IllegalArgumentException.class, () -> AuditLogService.validateSafeValues(Map.of("student_code", "9876543210")));
        assertThrows(IllegalArgumentException.class, () -> AuditLogService.validateSafeValues(Map.of("mobile", "2026-000123")));
    }

    @Test
    void certificateCodeAndFileChecksumAreAllowed() {
        // QA-086: issuing a certificate audits its number; QA-084 area: every upload audits a SHA-256 checksum.
        assertDoesNotThrow(() -> AuditLogService.validateSafeValues(Map.of("certificateCode", "CERT-2026-12-11-AB12CD34")));
        assertDoesNotThrow(() -> AuditLogService.validateSafeValues(Map.of("sha256",
                "1234567890123456789012345678901234567890123456789012345678901234")));
    }
}
