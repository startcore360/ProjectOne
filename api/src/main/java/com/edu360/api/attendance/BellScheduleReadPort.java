package com.edu360.api.attendance;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;
import java.util.UUID;

/** C2 bell schedule is the default shift source; institution overrides are layered by attendance policy. */
public interface BellScheduleReadPort {
    Optional<ShiftWindow> shiftFor(UUID tenantId, UUID institutionId, UUID staffUserId, LocalDate date);

    record ShiftWindow(LocalTime start, LocalTime end, String timezone) {}
}
