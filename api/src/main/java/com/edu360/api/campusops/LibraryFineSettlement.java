package com.edu360.api.campusops;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.edu360.api.finance.InstallmentSettlementPort;

/**
 * Marks a library fine PAID when its installment on the student's fee account is paid. A student fine on the fee
 * account is collected only through the fee screens, so this is the one place that closes it.
 * Not transactional on purpose, see {@link InstallmentSettlementPort}.
 */
@Component
class LibraryFineSettlement implements InstallmentSettlementPort {
    private final JdbcTemplate jdbc;
    private final CampusOperationsService.FeeAccountExtraChargePort feeAccount;

    LibraryFineSettlement(@Qualifier("jdbcTemplate") JdbcTemplate jdbc,
            CampusOperationsService.FeeAccountExtraChargePort feeAccount) {
        this.jdbc = jdbc;
        this.feeAccount = feeAccount;
    }

    @Override
    public void lockSources(UUID tenantId, List<UUID> installmentIds) {
        // One order for everybody, so two payments cannot block each other.
        for (UUID fine : openFinesOf(tenantId, installmentIds).stream().sorted().toList()) {
            jdbc.query("SELECT id FROM app.library_fine WHERE tenant_id=? AND id=? FOR UPDATE",
                    rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, fine);
        }
    }

    @Override
    public int installmentsPaid(UUID tenantId, List<UUID> installmentIds) {
        int changed = 0;
        for (UUID fine : openFinesOf(tenantId, installmentIds)) {
            changed += jdbc.update("""
                UPDATE app.library_fine SET amount_paid=amount-waived_amount,status='PAID'
                 WHERE tenant_id=? AND id=? AND status='OUTSTANDING'
                """, tenantId, fine);
        }
        return changed;
    }

    /** The open fines of the students who own these installments, kept only when linked to one of them. */
    private List<UUID> openFinesOf(UUID tenantId, List<UUID> installmentIds) {
        Set<UUID> candidates = new HashSet<>();
        for (UUID installment : installmentIds) {
            candidates.addAll(jdbc.query("""
                SELECT f.id
                  FROM app.student_installment si
                  JOIN app.student_fee_account sfa ON sfa.tenant_id=si.tenant_id
                   AND sfa.student_fee_account_id=si.student_fee_account_id
                  JOIN app.student_profile sp ON sp.tenant_id=sfa.tenant_id
                   AND sp.student_profile_id=sfa.student_profile_id
                  JOIN app.book_circulation c ON c.tenant_id=sp.tenant_id AND c.institution_id=si.institution_id
                   AND (c.borrower_student_profile_id=sp.student_profile_id
                     OR (c.borrower_student_profile_id IS NULL AND c.borrower_user_id=sp.user_account_id))
                  JOIN app.library_fine f ON f.tenant_id=c.tenant_id AND f.institution_id=c.institution_id
                   AND f.circulation_id=c.id
                 WHERE si.tenant_id=? AND si.student_installment_id=? AND f.status='OUTSTANDING'
                """, (rs, n) -> rs.getObject(1, UUID.class), tenantId, installment));
        }
        if (candidates.isEmpty()) return List.of();
        Set<UUID> paid = new HashSet<>(installmentIds);
        Map<UUID, CampusOperationsService.LinkedInstallment> links =
                feeAccount.linkedInstallments(tenantId, "LIBRARY_FINE", candidates);
        return candidates.stream()
                .filter(fine -> links.containsKey(fine) && paid.contains(links.get(fine).installmentId()))
                .toList();
    }
}
