package com.edu360.api.attendance;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/** C6-facing read-only attendance aggregate; no payroll calculation or write is performed here. */
public interface PayrollAttendanceReadPort {
    MonthlyAttendanceDays forMonth(UUID tenantId, UUID institutionId, UUID staffUserId, YearMonth month);

    record MonthlyAttendanceDays(int presentDays, int halfDays, int approvedLeaveDays,
            int absentWithoutLeaveDays) {}
}
