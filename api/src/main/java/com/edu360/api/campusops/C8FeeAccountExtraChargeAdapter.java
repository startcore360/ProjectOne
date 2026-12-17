package com.edu360.api.campusops;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.edu360.api.finance.FeeAssignmentService;

/**
 * Bridges C16 assessed charges to C8's canonical fee-account posting service.
 * This adapter deliberately contains no ledger SQL.
 */
@Component
public final class C8FeeAccountExtraChargeAdapter implements CampusOperationsService.FeeAccountExtraChargePort {
    private final FeeAssignmentService fees;

    public C8FeeAccountExtraChargeAdapter(FeeAssignmentService fees) {
        this.fees = fees;
    }

    @Override
    public boolean postReversalCredit(UUID tenantId,String sourceType,UUID sourceId,UUID referenceId,UUID actorUserId) {
        return fees.postReversalCredit(tenantId,sourceType,sourceId,referenceId,actorUserId);
    }

    @Override
    public void postExtraCharge(UUID tenantId, UUID institutionId, UUID studentProfileId,
            BigDecimal amount, String feeStructureReference, String sourceType,
            UUID sourceId, UUID actorUserId) {
        UUID installmentId = fees.postExtraCharge(tenantId, institutionId, studentProfileId,
                amount, feeStructureReference, sourceType, sourceId, actorUserId);
        if (installmentId == null) {
            throw new IllegalStateException("C8 did not confirm the extra-charge posting.");
        }
    }
}
