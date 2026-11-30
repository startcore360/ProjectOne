package com.edu360.api.finance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Narrow C8 integration seam for a non-payment charge attached to a student's fee account.
 *
 * <p>C8 currently exposes fee-structure assignment, installment generation, payment,
 * concession and read-model services, but no supported service for posting an additional
 * library or transport charge. C16 must not write directly to the append-only ledger.</p>
 *
 * <p>A future C8 adapter must validate tenant/institution/enrollment/fee-head scope,
 * enforce period locks, post idempotently by source type and source ID, and return the
 * canonical installment/charge reference. Implementations must not treat this port as
 * a payment or concession operation.</p>
 */
public interface ExtraStudentFeeChargePort {
    ChargePostingResult postExtraCharge(ExtraStudentFeeCharge charge);

    record ExtraStudentFeeCharge(
            UUID tenantId,
            UUID institutionId,
            UUID studentProfileId,
            UUID feeHeadId,
            BigDecimal amount,
            LocalDate dueDate,
            String sourceType,
            UUID sourceId,
            String sourceReference,
            UUID requestedByUserId) {
    }

    record ChargePostingResult(
            UUID studentFeeAccountId,
            UUID studentInstallmentId,
            String status,
            boolean created) {
    }
}
