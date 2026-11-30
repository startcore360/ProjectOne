package com.edu360.api.payroll;

import java.util.Optional;
import java.util.UUID;

/** Existing staff-bank source was not present in the inspected schema; implement this boundary when that source is added. */
public interface PayrollBankDetailsReadPort {
    Optional<BankDetails> findForStaff(UUID tenantId, UUID institutionId, UUID staffProfileId);

    record BankDetails(String accountHolder, String bankName, String accountNumber, String ifscCode) {}
}
