package com.edu360.api.academic;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A new grading scheme version (D5 createGradingScheme, EX-16). {@code bands} are the grade bands: each band
 * starts at {@code lowerPercent} and runs up to the next band. A draft may be saved without bands, but it can only
 * be activated once it has them (the database freezes bands when the version leaves DRAFT, PQ-38/PQ-43).
 */
public record CreateGradingSchemeRequest(
        UUID institutionId,
        @NotBlank @Size(min = 2, max = 100) String schemeName,
        @NotNull LocalDate effectiveFrom,
        @Valid @Size(max = 20) List<Band> bands
) {
    public CreateGradingSchemeRequest(UUID institutionId, String schemeName, LocalDate effectiveFrom) {
        this(institutionId, schemeName, effectiveFrom, null);
    }

    /** One grade band: label (1-5 characters), the lowest percentage that earns it, grade points, pass or not. */
    public record Band(
            @NotBlank @Size(min = 1, max = 5) String label,
            @NotNull BigDecimal lowerPercent,
            @NotNull BigDecimal gradePoints,
            boolean pass
    ) {}
}
