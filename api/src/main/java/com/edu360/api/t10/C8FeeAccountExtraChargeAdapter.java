package com.edu360.api.t10;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.edu360.api.finance.FeeAssignmentService;

/**
 * Bridges C16 assessed charges to C8's canonical fee-account posting service.
 * This adapter deliberately contains no ledger SQL.
 */
@Component
public final class C8FeeAccountExtraChargeAdapter implements T10DomainService.FeeAccountExtraChargePort {
    private final FeeAssignmentService fees;
    private final Set<String> postedInProcess = ConcurrentHashMap.newKeySet();

    public C8FeeAccountExtraChargeAdapter(FeeAssignmentService fees) {
        this.fees = fees;
    }

    @Override
    public void postExtraCharge(UUID tenantId, UUID institutionId, UUID studentProfileId,
            BigDecimal amount, String feeStructureReference, String sourceType,
            UUID sourceId, UUID actorUserId) {
        String key = tenantId + ":" + sourceType + ":" + sourceId;
        if (!postedInProcess.add(key)) return;
        try {
            UUID installmentId = fees.postExtraCharge(tenantId, institutionId, studentProfileId,
                    amount, feeStructureReference, sourceType, sourceId, actorUserId);
            if (installmentId == null) {
                throw new IllegalStateException("C8 did not confirm the extra-charge posting.");
            }
        } catch (RuntimeException ex) {
            postedInProcess.remove(key);
            throw ex;
        }
    }
}
