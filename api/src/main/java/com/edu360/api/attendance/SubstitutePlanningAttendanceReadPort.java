package com.edu360.api.attendance;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** C7-facing read-only list of staff absent or on approved leave for a school day. */
public interface SubstitutePlanningAttendanceReadPort {
    List<StaffAway> staffAwayOn(UUID tenantId, UUID institutionId, LocalDate date);

    record StaffAway(UUID staffUserId, String displayName, String departmentOrClass, String status) {}
}
