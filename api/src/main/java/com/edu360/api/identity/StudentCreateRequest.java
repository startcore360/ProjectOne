package com.edu360.api.identity;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
        @Schema(description = "Optional admission number the school already uses (for example from a bulk file). "
                + "When blank, the institution's Student ID format generates one.")
        @Size(max = 40) String admissionNumber
) {
    /** Callers that do not supply an admission number. */
    public StudentCreateRequest(UUID institutionId, String fullName, LocalDate dateOfBirth,
            LocalDate admissionDate, UUID sectionId, UUID academicSessionId, Boolean createLogin,
            String rollNumber) {
        this(institutionId, fullName, dateOfBirth, admissionDate, sectionId, academicSessionId,
                createLogin, rollNumber, null);
    }

    /** Backwards-compatible constructor for existing API tests and clients. */
    public StudentCreateRequest(UUID institutionId, String fullName, LocalDate dateOfBirth,
            LocalDate admissionDate, UUID sectionId, UUID academicSessionId, Boolean createLogin) {
        this(institutionId, fullName, dateOfBirth, admissionDate, sectionId, academicSessionId,
                createLogin, null, null);
    }
}
