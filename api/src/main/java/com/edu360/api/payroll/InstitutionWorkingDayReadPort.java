package com.edu360.api.payroll;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;

/** Read-only working-day calendar boundary; returns institution working dates for one staff member. */
public interface InstitutionWorkingDayReadPort {
    Set<LocalDate> workingDays(UUID tenantId, UUID institutionId, UUID staffUserId, YearMonth month);
}
