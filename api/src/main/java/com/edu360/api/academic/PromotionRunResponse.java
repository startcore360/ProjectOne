package com.edu360.api.academic;

import java.time.Instant;
import java.util.UUID;
import java.util.Map;

public record PromotionRunResponse(
        UUID promotionRunId,
        UUID institutionId,
        UUID fromSessionId,
        UUID toSessionId,
        String status,
        UUID approvalRequestId,
        Instant executedAt,
        Instant createdAt,
        Instant undoUntil,
        Map<String,Object> executionSummary,
        String message
) {
    public static PromotionRunResponse from(PromotionRun p) {
        return from(p, null);
    }
    public static PromotionRunResponse from(PromotionRun p, String message) {
        return new PromotionRunResponse(
                p.getId().getPromotionRunId(), p.getInstitutionId(), p.getFromSessionId(),
                p.getToSessionId(), p.getStatus(), p.getApprovalRequestId(), p.getExecutedAt(),
                p.getCreatedAt(), p.getUndoUntil(), p.getExecutionSummary(), message);
    }
}
