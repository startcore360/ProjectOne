package com.edu360.api.attendance;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.institution.StaffProfileRepository;
import com.edu360.api.selfservice.StaffLeaveReadPort;

/** Delegates to C5's existing approved-leave read port; does not query or mutate the leave ledger directly. */
@Repository
public class C5ApprovedStaffLeaveReadAdapter implements ApprovedStaffLeaveReadPort {
    private final StaffLeaveReadPort leaveReadPort;
    private final StaffProfileRepository staffProfiles;

    public C5ApprovedStaffLeaveReadAdapter(StaffLeaveReadPort leaveReadPort,
            StaffProfileRepository staffProfiles) {
        this.leaveReadPort = leaveReadPort;
        this.staffProfiles = staffProfiles;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasApprovedLeave(UUID tenantId, UUID institutionId, UUID staffUserId, LocalDate date) {
        var profile = staffProfiles.findByIdTenantIdAndUserAccountId(tenantId, staffUserId).orElse(null);
        if (profile == null) return false;
        UUID staffProfileId = profile.getStaffProfileId();
        return leaveReadPort.approvedLeavePeriods(tenantId, institutionId, date, date).stream()
                .anyMatch(period -> staffProfileId.equals(period.staffProfileId())
                        && !date.isBefore(period.startDate()) && !date.isAfter(period.endDate()));
    }
}
