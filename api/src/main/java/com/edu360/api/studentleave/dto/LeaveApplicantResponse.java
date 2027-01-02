package com.edu360.api.studentleave.dto;

import java.util.UUID;

/** A student the signed-in person may apply leave for: a college student themself, or a parent's child. */
public record LeaveApplicantResponse(
        UUID studentId,
        UUID enrollmentId,
        String studentName,
        String sectionLabel,
        UUID institutionId,
        String institutionType) {
}
