package com.edu360.api.payroll;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/** Read boundary for the latest approved and effective staff payout account revision. */
public interface PayrollBankDetailsReadPort {
    Optional<BankDetails> findForStaff(UUID tenantId, UUID institutionId, UUID staffProfileId);

    record BankDetails(String accountHolder, String bankName, String accountNumber, String ifscCode,
            LocalDate effectiveFrom) {}
}
