package com.edu360.api.academic;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record OpenAcademicYearRequest(
        @NotNull UUID institutionId,
        @NotNull UUID fromSessionId,
        @NotBlank @Size(min=4,max=20) String sessionLabel,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate,
        @NotNull Integer academicYear) {}
