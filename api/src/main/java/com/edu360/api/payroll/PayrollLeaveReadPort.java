package com.edu360.api.payroll;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.selfservice.StaffLeaveReadPort;

/**
 * Payroll's C5 adapter. Delegates to the established C5 read service and never queries
 * the leave ledger itself. Working-day filtering is performed by the institution calendar
 * in the payroll orchestration layer.
 */
@Component
public class PayrollLeaveReadPort {
    private final StaffLeaveReadPort staffLeaveReadPort;

    public PayrollLeaveReadPort(StaffLeaveReadPort staffLeaveReadPort) {
        this.staffLeaveReadPort = staffLeaveReadPort;
    }

    @Transactional(readOnly = true)
    public LeaveMonthData forMonth(UUID tenantId, UUID institutionId, YearMonth month) {
        LocalDate from = month.atDay(1);
        LocalDate through = month.atEndOfMonth();
        return new LeaveMonthData(
                staffLeaveReadPort.approvedLeavePeriods(tenantId, institutionId, from, through),
                staffLeaveReadPort.unpaidLeaveDays(tenantId, institutionId, from, through));
    }

    public record LeaveMonthData(
            List<StaffLeaveReadPort.ApprovedLeavePeriod> approvedPeriods,
            List<StaffLeaveReadPort.UnpaidLeaveDays> unpaidPeriods) {
        public LeaveMonthData {
            approvedPeriods = List.copyOf(approvedPeriods);
            unpaidPeriods = List.copyOf(unpaidPeriods);
        }
    }
}
