package com.edu360.api.studentleave.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Apply for student leave. halfDayPart is optional (the screen does not send it); a half day defaults to
 * FIRST_HALF because app.leave_request requires a part for HALF_DAY.
 */
public record StudentLeaveCreateRequest(
        @NotNull UUID enrollmentId,
        @NotNull LocalDate fromDate,
        @NotNull LocalDate toDate,
        @NotBlank @Pattern(regexp = "FULL_DAY|HALF_DAY", message = "unit must be FULL_DAY or HALF_DAY") String unit,
        @NotBlank @Size(min = 5, max = 500, message = "Write a reason of 5 to 500 characters.") String reason,
        UUID documentFileId,
        @Pattern(regexp = "FIRST_HALF|SECOND_HALF", message = "halfDayPart must be FIRST_HALF or SECOND_HALF") String halfDayPart) {
}
