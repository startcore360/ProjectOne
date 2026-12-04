package com.edu360.api.identity;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record StudentCreateRequest(
        @NotNull UUID institutionId,
        @NotBlank @Size(max = 150) String fullName,
        LocalDate dateOfBirth,
        LocalDate admissionDate,
        @NotNull UUID sectionId,
        @NotNull UUID academicSessionId,
        @Schema(description = "Optional override. College defaults to enabled; school follows its class login switch.")
        Boolean createLogin,
        @Size(max = 30) String rollNumber,
        @Schema(description = "Optional admission number the school already uses. When blank, the institution's Student ID format generates one.")
        @Size(max = 40) String admissionNumber,
        @Pattern(regexp = "FEMALE|MALE|NON_BINARY|UNDISCLOSED") String gender,
        @Size(max = 40) String bloodGroup,
        @Size(max = 2000) String allergies,
        @Size(max = 4000) String medicalNote,
        @Size(max = 80) String category,
        @Size(max = 80) String quota,
        @Size(max = 200) String previousInstitution,
        @Size(max = 250) String addressLine1,
        @Size(max = 250) String addressLine2,
        @Size(max = 100) String city,
        @Size(max = 100) String stateRegion,
        @Size(max = 20) String postalCode,
        @Size(max = 2) String countryCode,
        @Size(max = 150) String emergencyContactName,
        @Size(max = 30) String emergencyContactMobile,
        @Size(max = 60) String emergencyContactRelationship
) {
    public StudentCreateRequest(UUID institutionId, String fullName, LocalDate dateOfBirth,
            LocalDate admissionDate, UUID sectionId, UUID academicSessionId, Boolean createLogin,
            String rollNumber, String admissionNumber) {
        this(institutionId, fullName, dateOfBirth, admissionDate, sectionId, academicSessionId,
                createLogin, rollNumber, admissionNumber, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null);
    }

    public StudentCreateRequest(UUID institutionId, String fullName, LocalDate dateOfBirth,
            LocalDate admissionDate, UUID sectionId, UUID academicSessionId, Boolean createLogin,
            String rollNumber) {
        this(institutionId, fullName, dateOfBirth, admissionDate, sectionId, academicSessionId,
                createLogin, rollNumber, null);
    }

    public StudentCreateRequest(UUID institutionId, String fullName, LocalDate dateOfBirth,
            LocalDate admissionDate, UUID sectionId, UUID academicSessionId, Boolean createLogin) {
        this(institutionId, fullName, dateOfBirth, admissionDate, sectionId, academicSessionId,
                createLogin, null, null);
    }
}
