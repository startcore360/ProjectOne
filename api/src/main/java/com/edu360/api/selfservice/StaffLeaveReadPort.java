package com.edu360.api.selfservice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Read-only integration boundary for C6 payroll and C7 timetable.
 * Implementations return only approved staff leave and confirmed unpaid days.
 */
public interface StaffLeaveReadPort {
    List<ApprovedLeavePeriod> approvedLeavePeriods(
            UUID tenantId, UUID institutionId, LocalDate from, LocalDate through);

    List<UnpaidLeaveDays> unpaidLeaveDays(
            UUID tenantId, UUID institutionId, LocalDate from, LocalDate through);

    record ApprovedLeavePeriod(UUID staffProfileId, LocalDate startDate, LocalDate endDate) {}

    /** offDaysBetween: the off days the institution's rule counted in this request (UD-53, UD-59). Empty when it was off. */
    record UnpaidLeaveDays(UUID staffProfileId, LocalDate startDate, LocalDate endDate, BigDecimal days,
            List<LocalDate> offDaysBetween) {
        public UnpaidLeaveDays { offDaysBetween = List.copyOf(offDaysBetween); }
    }
}
