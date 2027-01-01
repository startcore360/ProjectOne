package com.edu360.api.finance;

import com.edu360.api.exception.BusinessRuleViolationException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** The steps that every approved reduction of a fee shares: a discount (concession) and a scholarship. */
@Component
@RequiredArgsConstructor
public class FeeCredits {
    private final NamedParameterJdbcTemplate jdbc;
    private final InstallmentSettlementPort settlement;

    /** Locks in the order of the payment services: first the library fine, then the instalment. Read the amount due after this. */
    void lock(UUID tenantId, List<UUID> installmentIds) {
        settlement.lockSources(tenantId, installmentIds);
        InstallmentLock.lock(jdbc, tenantId, installmentIds);
    }

    /** The database refuses a locked month too; this gives the approver a message that says what to do. */
    void requireOpenMonth(UUID tenantId, UUID institutionId, LocalDate today, String errorCode, String credit, String waiting) {
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT app.is_period_locked(:tenantId, :institutionId, :today)",
                new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId)
                        .addValue("today", today), Boolean.class))) {
            throw new BusinessRuleViolationException(errorCode, "This month's accounts are locked, so the " + credit
                    + " cannot be taken off the fees now. Unlock the month, or approve next month. The " + waiting + " keeps waiting.");
        }
    }

    /**
     * The instalments with an online payment that is not finished. The parent may already have paid the old amount; with
     * another amount that payment would not be booked. A checkout the parent left counts until it expires (15 minutes),
     * like in the late fee job; money that still arrives after that goes to a reconciliation case.
     */
    static Set<UUID> withOpenPayment(NamedParameterJdbcTemplate jdbc, UUID tenantId, Collection<UUID> installmentIds) {
        return new HashSet<>(jdbc.queryForList("""
            SELECT DISTINCT pii.student_installment_id
              FROM app.payment_intent_item pii
              JOIN app.payment p ON p.tenant_id=pii.tenant_id AND p.payment_id=pii.payment_id
             WHERE pii.tenant_id=:tenantId AND pii.student_installment_id IN (:ids) AND p.status IN ('STARTED','PENDING')
               AND (p.expires_at IS NULL OR p.expires_at > now())
            """, Map.of("tenantId", tenantId, "ids", installmentIds), UUID.class));
    }

    /**
     * Marks the instalments with nothing left to pay as paid by credit. Otherwise they would stay "unpaid" with an
     * amount due of zero: shown as overdue, reminded, and carried to the next year.
     */
    void settleWhenNothingLeft(UUID tenantId, Collection<UUID> installmentIds, UUID actorUserId) {
        List<UUID> settled = jdbc.queryForList("""
            UPDATE app.student_installment si
               SET status='PAID', settled_by='CREDIT', paid_at=now(), updated_at=now(), updated_by=:actorId
             WHERE si.tenant_id=:tenantId AND si.student_installment_id IN (:ids) AND si.status='UNPAID'
               AND EXISTS (SELECT 1 FROM app.v_installment_net_due d
                            WHERE d.tenant_id=si.tenant_id AND d.student_installment_id=si.student_installment_id AND d.net_due<=0)
            RETURNING si.student_installment_id
            """, Map.of("tenantId", tenantId, "ids", installmentIds, "actorId", actorUserId), UUID.class);
        if (!settled.isEmpty()) settlement.installmentsPaid(tenantId, settled);
    }
}
