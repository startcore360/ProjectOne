package com.edu360.api.attendance;

import java.time.LocalDate;
import java.util.UUID;

/** Reads holidays from the institution's canonical academic calendar; never maintains a second list. */
public interface AcademicCalendarReadPort {
    boolean isHoliday(UUID tenantId, UUID institutionId, LocalDate date);
}
