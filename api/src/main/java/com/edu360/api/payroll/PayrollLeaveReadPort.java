package com.edu360.api.payroll;

import java.time.YearMonth;
import java.util.UUID;

/**
 * Narrow C5 boundary required by payroll. Implementations must return approved leave
 * split into paid and loss-of-pay days for the same tenant, institution and staff profile.
 * No leave balances or personal leave reasons are exposed to payroll.
 */
public interface PayrollLeaveReadPort {
    ApprovedLeaveDays forMonth(UUID tenantId, UUID institutionId, UUID staffProfileId, YearMonth month);

    record ApprovedLeaveDays(int paidLeaveDays, int lossOfPayDays) {
        public ApprovedLeaveDays {
            if (paidLeaveDays < 0 || lossOfPayDays < 0) {
                throw new IllegalArgumentException("Approved leave day counts cannot be negative.");
            }
        }
    }
}
