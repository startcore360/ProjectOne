package com.edu360.api.institution;

import java.time.LocalDate;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * A staff member's personal details (migration 144 + 131 + 01_schema): the same set the staff import carries.
 * Read and written only with STAFF_RECORD_MANAGE in the staff member's scope; every read is audited as a sensitive view.
 * Salary and bank are not here: they have their own approval flow.
 * {@code version} is the row version, returned on read and echoed in If-Match on save.
 */
public record StaffPersonalDetails(
        LocalDate dateOfBirth,
        @Pattern(regexp = "^$|FEMALE|MALE|NON_BINARY|UNDISCLOSED", message = "Choose a gender from the list.") String gender,
        @Pattern(regexp = "^$|A\\+|A-|B\\+|B-|AB\\+|AB-|O\\+|O-", message = "Choose a blood group from the list.") String bloodGroup,
        @Size(max = 150) String fatherOrSpouseName,
        @Pattern(regexp = "^$|SINGLE|MARRIED|WIDOWED|DIVORCED|UNDISCLOSED", message = "Choose a marital status from the list.") String maritalStatus,
        @Size(max = 80) String nationality,
        @Email(message = "Enter a valid email address.") @Size(max = 254) String personalEmail,
        @Pattern(regexp = "^$|^\\+[1-9][0-9]{7,14}$", message = "Enter the mobile with its country code, for example +919876543210.") String personalMobile,
        @Size(max = 200) String addressLine1,
        @Size(max = 200) String addressLine2,
        @Size(max = 100) String city,
        @Size(max = 100) String stateRegion,
        @Pattern(regexp = "^$|^[0-9A-Za-z -]{3,12}$", message = "Enter a PIN or postal code of 3 to 12 letters or digits.") String postalCode,
        @Pattern(regexp = "^$|^[A-Z]{2}$", message = "Use the two-letter country code, for example IN.") String countryCode,
        @Pattern(regexp = "^$|^[0-9A-Za-z]{4}$", message = "Enter only the last 4 letters or digits of the ID.") String nationalIdLast4,
        @Size(max = 150) String emergencyContactName,
        @Size(max = 60) String emergencyContactRelationship,
        @Pattern(regexp = "^$|^\\+[1-9][0-9]{7,14}$", message = "Enter the emergency mobile with its country code, for example +919876543210.") String emergencyContactMobile,
        @Size(max = 500) String allergies,
        @Size(max = 1000) String medicalNote,
        Integer version) {
}
