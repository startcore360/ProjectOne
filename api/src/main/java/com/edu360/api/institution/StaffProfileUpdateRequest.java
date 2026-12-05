package com.edu360.api.institution;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record StaffProfileUpdateRequest(
        @Size(min = 1, max = 30) String staffCode,
        @Size(min = 1, max = 150) String fullName,
        LocalDate dateOfBirth,
        @Email @Pattern(regexp = "^$|^.{3,254}$", message = "Enter a valid personal email address.") String personalEmail,
        @Pattern(regexp = "^$|^\\+[1-9][0-9]{7,14}$", message = "Enter a valid mobile number with its country code.") String personalMobile,
        @Pattern(regexp = "^$|^[0-9A-Za-z]{4}$", message = "Enter exactly four letters or digits.") String nationalIdLast4,
        UUID photoFileId,
        String employmentStatus,
        String staffCategory,
        LocalDate joinedOn,
        LocalDate leftOn,
        /** PERMANENT, CONTRACT, PART_TIME or VISITING. */
        String employmentType,
        @Size(max = 200) String qualification,
        /** Years of experience, 0 to 60. */
        java.math.BigDecimal experienceYears
) {
    /** The form without employment details, kept for existing callers. */
    public StaffProfileUpdateRequest(String staffCode, String fullName, LocalDate dateOfBirth, String personalEmail,
            String personalMobile, String nationalIdLast4, UUID photoFileId, String employmentStatus,
            String staffCategory, LocalDate joinedOn, LocalDate leftOn) {
        this(staffCode, fullName, dateOfBirth, personalEmail, personalMobile, nationalIdLast4, photoFileId,
                employmentStatus, staffCategory, joinedOn, leftOn, null, null, null);
    }
}
