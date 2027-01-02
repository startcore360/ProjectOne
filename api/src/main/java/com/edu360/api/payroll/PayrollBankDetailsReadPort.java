package com.edu360.api.payroll;

import java.util.Optional;
import java.util.UUID;

/** Read boundary for the latest approved and effective staff payout account revision. */
public interface PayrollBankDetailsReadPort {
    Optional<BankDetails> findForStaff(UUID tenantId, UUID institutionId, UUID staffProfileId);

    /** Resolves the approved account effective on the payroll payment date. */
    default Optional<BankDetails> findForStaff(UUID tenantId, UUID institutionId, UUID staffProfileId,
            java.time.LocalDate asOf) {
        return findForStaff(tenantId,institutionId,staffProfileId);
    }

    record BankDetails(String accountHolder, String bankName, String accountNumber, String ifscCode) {}
}
