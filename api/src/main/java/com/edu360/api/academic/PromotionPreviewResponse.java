package com.edu360.api.academic;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record PromotionPreviewResponse(
        UUID promotionRunId,
        List<SectionPreview> sections,
        int promotedCount,
        int detainedCount,
        int heldBackCount,
        int graduatingCount) {
    public record SectionPreview(UUID sourceSectionId, String sectionName, List<StudentDecision> students,
            int promotedCount, int detainedCount, int heldBackCount, int graduatingCount) {}
    public record StudentDecision(UUID promotionRunItemId, UUID enrollmentId, UUID studentProfileId,
            String studentName, String studentCode, String decision, BigDecimal resultPercentage,
            String reason, UUID targetSectionId, boolean overridden, String executionStatus, String executionMessage) {}
}
