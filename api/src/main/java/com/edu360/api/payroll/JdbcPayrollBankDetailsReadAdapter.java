package com.edu360.api.payroll;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Resolves only the exact approved payout revision effective on the requested date. */
@Repository
public class JdbcPayrollBankDetailsReadAdapter implements PayrollBankDetailsReadPort {
    private final JdbcTemplate jdbc;
    private final BankAccountFieldEncryption encryption;

    public JdbcPayrollBankDetailsReadAdapter(JdbcTemplate jdbc, BankAccountFieldEncryption encryption) {
        this.jdbc = jdbc; this.encryption = encryption;
    }

    @Override
    public Optional<BankDetails> findForStaff(UUID tenantId, UUID institutionId, UUID staffProfileId) {
        return findForStaff(tenantId,institutionId,staffProfileId,java.time.LocalDate.now());
    }

    @Override
    public Optional<BankDetails> findForStaff(UUID tenantId, UUID institutionId, UUID staffProfileId,
            java.time.LocalDate asOf) {
        return jdbc.query("""
                SELECT b.account_holder_name,b.bank_name,b.account_number,b.account_number_ciphertext,b.account_number_key_id,b.ifsc_code
                  FROM app.staff_payout_bank_revision b
                  JOIN app.staff_payout_bank_decision d
                    ON d.tenant_id=b.tenant_id AND d.institution_id=b.institution_id
                   AND d.staff_payout_bank_revision_id=b.staff_payout_bank_revision_id
                   AND d.approval_request_id=b.approval_request_id AND d.decision='APPROVED'
                 WHERE b.tenant_id=? AND b.institution_id=? AND b.staff_profile_id=?
                   AND b.effective_from<=?
                 ORDER BY b.effective_from DESC,b.revision_no DESC
                 LIMIT 1
                """, rs -> rs.next() ? Optional.of(new BankDetails(
                    rs.getString("account_holder_name"),rs.getString("bank_name"),
                    rs.getBytes("account_number_ciphertext") != null
                        ? encryption.decrypt(rs.getBytes("account_number_ciphertext"),rs.getString("account_number_key_id"))
                        : rs.getString("account_number"),
                    rs.getString("ifsc_code"))) : Optional.empty(),
                tenantId,institutionId,staffProfileId,asOf);
    }
}
