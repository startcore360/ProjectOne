package com.edu360.api.finance;

import java.util.List;
import java.util.UUID;

/**
 * Tells the module that raised a charge that its fee installment has been paid. Finance calls it from every
 * place that sets an installment to PAID, inside the payment transaction, and never writes the other module's
 * tables itself.
 *
 * <p>Implementations must not be {@code @Transactional}: the gateway path runs them inside a savepoint, and a
 * transactional proxy would mark the whole payment for rollback when they fail.
 */
public interface InstallmentSettlementPort {

    /**
     * Locks the source records of these installments. Called before finance locks the installments, because a
     * waiver locks in the order source record, then installment. The same order here prevents a deadlock.
     */
    void lockSources(UUID tenantId, List<UUID> installmentIds);

    /**
     * Marks the source records of these installments as paid. Calling it again changes nothing.
     *
     * @return how many source records were changed
     */
    int installmentsPaid(UUID tenantId, List<UUID> installmentIds);
}
