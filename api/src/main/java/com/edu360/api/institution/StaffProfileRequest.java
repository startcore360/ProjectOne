package com.edu360.api.institution;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record StaffProfileRequest(
        String staffCode,
        @NotBlank @Size(min = 1, max = 150) String fullName,
        LocalDate dateOfBirth,
        @jakarta.validation.constraints.NotBlank @Email @Size(min = 3, max = 254) String officialEmail,
        String initialRoleCode,
        @Email @Pattern(regexp = "^$|^.{3,254}$", message = "Enter a valid personal email address.") String personalEmail,
        @Pattern(regexp = "^$|^\\+[1-9][0-9]{7,14}$", message = "Enter a valid mobile number with its country code.") String personalMobile,
        @Pattern(regexp = "^$|^[0-9A-Za-z]{4}$", message = "Enter exactly four letters or digits.") String nationalIdLast4,
        UUID photoFileId,
        String employmentStatus,
        String staffCategory,
        LocalDate joinedOn,
        LocalDate leftOn,
        UUID institutionId,
        /** PERMANENT, CONTRACT, PART_TIME or VISITING. Optional. */
        String employmentType,
        @Size(max = 200) String qualification,
        /** Years of experience, 0 to 60. Optional. */
        java.math.BigDecimal experienceYears
) {
    /** 14-argument form: an institution chosen, no employment details. */
    public StaffProfileRequest(String staffCode, String fullName, LocalDate dateOfBirth, String officialEmail,
            String initialRoleCode, String personalEmail, String personalMobile, String nationalIdLast4,
            UUID photoFileId, String employmentStatus, String staffCategory, LocalDate joinedOn, LocalDate leftOn,
            UUID institutionId) {
        this(staffCode, fullName, dateOfBirth, officialEmail, initialRoleCode, personalEmail, personalMobile,
                nationalIdLast4, photoFileId, employmentStatus, staffCategory, joinedOn, leftOn, institutionId,
                null, null, null);
    }

    /** Existing 13-argument form: no institution chosen (the actor's own institution scope applies). */
    public StaffProfileRequest(String staffCode, String fullName, LocalDate dateOfBirth, String officialEmail,
            String initialRoleCode, String personalEmail, String personalMobile, String nationalIdLast4,
            UUID photoFileId, String employmentStatus, String staffCategory, LocalDate joinedOn, LocalDate leftOn) {
        this(staffCode, fullName, dateOfBirth, officialEmail, initialRoleCode, personalEmail, personalMobile,
                nationalIdLast4, photoFileId, employmentStatus, staffCategory, joinedOn, leftOn, null, null, null, null);
    }
}
