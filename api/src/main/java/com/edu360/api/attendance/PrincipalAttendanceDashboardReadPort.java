package com.edu360.api.attendance;

import java.time.LocalDate;
import java.util.UUID;

/** C9-facing Principal dashboard counts, scoped to one tenant and institution. */
public interface PrincipalAttendanceDashboardReadPort {
    DashboardCounts countsFor(UUID tenantId, UUID institutionId, LocalDate date);

    record DashboardCounts(int present, int late, int absent, int onLeave, int notYetIn) {}
}
