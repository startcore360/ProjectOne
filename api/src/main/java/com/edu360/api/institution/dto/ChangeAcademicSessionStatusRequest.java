package com.edu360.api.institution.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Moves an academic year along its life: PLANNED -> ACTIVE (start), ACTIVE -> CLOSED (close),
 * CLOSED -> ACTIVE (reopen, reason required).
 */
public record ChangeAcademicSessionStatusRequest(
        @NotBlank(message = "Choose the new status.")
        @Pattern(regexp = "^(ACTIVE|CLOSED)$", message = "status must be ACTIVE or CLOSED")
        String status,

        @Size(max = 500, message = "Use at most 500 characters.")
        String reason) {
}
