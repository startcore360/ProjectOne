package com.edu360.api.attendance;

import java.time.LocalDate;
import java.util.UUID;

/** Read-only adapter to C5; approved leave always takes precedence over absence. */
public interface ApprovedStaffLeaveReadPort {
    boolean hasApprovedLeave(UUID tenantId, UUID institutionId, UUID staffUserId, LocalDate date);
}
