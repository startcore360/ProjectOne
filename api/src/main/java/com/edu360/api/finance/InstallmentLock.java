package com.edu360.api.finance;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Locks instalments before their amount is read.
 *
 * WHY a statement of its own: a query that locks and adds up the ledger at once keeps the old total when it had to
 * wait for the lock. A payment that waited for a scholarship approval would then take the amount from before it.
 */
final class InstallmentLock {
    private InstallmentLock() {}

    static void lock(NamedParameterJdbcTemplate jdbc, UUID tenantId, List<UUID> installmentIds) {
        jdbc.queryForList("""
            SELECT student_installment_id FROM app.student_installment
             WHERE tenant_id=:tenantId AND student_installment_id IN (:installmentIds)
             ORDER BY student_fee_account_id, due_date, installment_no, student_installment_id
             FOR UPDATE
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("installmentIds", installmentIds));
    }
}
