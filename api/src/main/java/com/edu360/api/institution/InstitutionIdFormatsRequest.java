package com.edu360.api.institution;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Student and Staff ID styles of one institution. {@code reason} is required only when a style that is
 * already in use (codes have been made from it) changes: existing IDs stay the same, only new people get
 * the new style, and the reason is kept in the audit log.
 */
public record InstitutionIdFormatsRequest(
        @NotBlank String studentIdFormat,
        String staffIdFormat,
        @Size(max = 500) String reason
) {
    /** Institution creation: a brand-new institution has no IDs yet, so no reason is needed. */
    public InstitutionIdFormatsRequest(String studentIdFormat, String staffIdFormat) {
        this(studentIdFormat, staffIdFormat, null);
    }
}
