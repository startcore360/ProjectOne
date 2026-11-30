package com.edu360.api.payroll;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.attendance.StaffAttendancePolicyService;
import com.edu360.api.attendance.StaffDailyAttendanceService;

/** Uses C13's canonical attendance policy and academic calendar; does not maintain a payroll calendar. */
@Repository
public class InstitutionWorkingDayReadAdapter implements InstitutionWorkingDayReadPort {
    private final StaffAttendancePolicyService attendancePolicy;

    public InstitutionWorkingDayReadAdapter(StaffAttendancePolicyService attendancePolicy) {
        this.attendancePolicy=attendancePolicy;
    }

    @Override
    @Transactional(readOnly=true)
    public Set<LocalDate> workingDays(UUID tenantId,UUID institutionId,UUID staffUserId,YearMonth month) {
        if(tenantId==null || institutionId==null || staffUserId==null || month==null) {
            throw new IllegalArgumentException("Tenant, institution, staff member and payroll month are required.");
        }
        Set<LocalDate> result=new LinkedHashSet<>();
        for(LocalDate date=month.atDay(1);!date.isAfter(month.atEndOfMonth());date=date.plusDays(1)) {
            StaffAttendancePolicyService.Policy policy=attendancePolicy.get(
                    tenantId,institutionId,staffUserId,date);
            if(attendancePolicy.isHoliday(tenantId,institutionId,date)) continue;
            if(StaffDailyAttendanceService.isWeeklyOff(policy.weeklyOffDays(),
                    policy.alternateSaturdayOff(),policy.alternateSaturdayAnchor(),date)) continue;
            // Approved leave is still a scheduled working day. C5 separately decides paid/unpaid leave.
            result.add(date);
        }
        return Set.copyOf(result);
    }
}
