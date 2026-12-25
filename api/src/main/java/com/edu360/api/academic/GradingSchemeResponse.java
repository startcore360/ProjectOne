package com.edu360.api.academic;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record GradingSchemeResponse(
        UUID gradingSchemeVersionId,
        UUID institutionId,
        String schemeName,
        int versionNo,
        String status,
        LocalDate effectiveFrom,
        Instant createdAt,
        List<BandView> bands
) {
    /** A grade band as shown to the Admin; highest band first. */
    public record BandView(String label, BigDecimal lowerPercent, BigDecimal gradePoints, boolean pass) {}

    public static GradingSchemeResponse from(GradingSchemeVersion g) {
        return from(g, List.of());
    }

    public static GradingSchemeResponse from(GradingSchemeVersion g, List<BandView> bands) {
        return new GradingSchemeResponse(
                g.getId().getGradingSchemeVersionId(),
                g.getInstitutionId(),
                g.getSchemeName(),
                g.getVersionNo(),
                g.getStatus(),
                g.getEffectiveFrom(),
                g.getCreatedAt(),
                bands == null ? List.of() : List.copyOf(bands)
        );
    }
}
