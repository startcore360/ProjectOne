package com.edu360.api.academic.service;

import java.util.List;
import java.util.UUID;

/**
 * Outbound boundary for parent-facing attendance messages.
 *
 * Implementations must enqueue or otherwise defer delivery until the attendance transaction
 * commits. The default is deliberately a no-op: this module does not select a messaging provider.
 */
@FunctionalInterface
public interface AttendanceMessagePort {
    AttendanceMessagePort NO_OP = (tenantId, institutionId, sessionId, enrollmentIds) -> { };

    void attendanceRecorded(UUID tenantId, UUID institutionId, UUID attendanceSessionId,
            List<UUID> enrollmentIds);
}
