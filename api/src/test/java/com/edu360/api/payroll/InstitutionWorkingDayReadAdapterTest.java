package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.edu360.api.attendance.StaffAttendancePolicyService;

@ExtendWith(MockitoExtension.class)
class InstitutionWorkingDayReadAdapterTest {
    @Mock StaffAttendancePolicyService attendancePolicy;
    @InjectMocks InstitutionWorkingDayReadAdapter adapter;

    @Test
    @DisplayName("Payroll working dates come from C13 attendance policy and exclude calendar holidays and weekly offs")
    void usesCanonicalAttendanceCalendar() {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),staff=UUID.randomUUID();
        YearMonth month=YearMonth.of(2026,11);
        var policy=new StaffAttendancePolicyService.Policy(0,0,180,360,List.of(7),false,null,
                LocalTime.of(9,0),LocalTime.of(17,0),"Asia/Kolkata");
        when(attendancePolicy.get(eq(tenant),eq(institution),eq(staff),any(LocalDate.class))).thenReturn(policy);
        when(attendancePolicy.isHoliday(eq(tenant),eq(institution),any(LocalDate.class))).thenAnswer(inv->{
            LocalDate day=inv.getArgument(2);return day.equals(LocalDate.of(2026,11,5));
        });
        when(attendancePolicy.isWeeklyOff(eq(policy),any(LocalDate.class))).thenAnswer(inv->{
            LocalDate day=inv.getArgument(1);return day.getDayOfWeek()==java.time.DayOfWeek.SUNDAY;
        });

        var dates=adapter.workingDays(tenant,institution,staff,month);

        assertFalse(dates.contains(LocalDate.of(2026,11,5)));
        assertFalse(dates.contains(LocalDate.of(2026,11,1)));
        assertTrue(dates.contains(LocalDate.of(2026,11,2)));
    }
}
