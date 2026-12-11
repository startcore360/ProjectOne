package com.edu360.api.attendance;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;

class StaffDailyAttendanceServiceCheckOutTest {
    private final UUID tenant=UUID.randomUUID(), institution=UUID.randomUUID(), staff=UUID.randomUUID();

    private StaffAttendancePolicyService policy() {
        StaffAttendancePolicyService policies=org.mockito.Mockito.mock(StaffAttendancePolicyService.class);
        org.mockito.Mockito.when(policies.get(any(),any(),any(),any())).thenReturn(
                new StaffAttendancePolicyService.Policy(5,10,180,360,List.of(7),false,null,
                        java.time.LocalTime.of(8,0),java.time.LocalTime.of(16,0),"Asia/Kolkata"));
        return policies;
    }

    @Test
    @SuppressWarnings({"unchecked","rawtypes"})
    void refusesCheckOutWhenNoCheckInExists() {
        JdbcTemplate jdbc=org.mockito.Mockito.mock(JdbcTemplate.class);
        StaffAttendancePolicyService policies=policy();
        doReturn("Asia/Kolkata").when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));
        doReturn(List.of()).when(jdbc).query(anyString(),any(RowMapper.class),any(Object[].class));
        var service=new StaffDailyAttendanceService(jdbc,policies);

        assertThatThrownBy(() -> service.checkOut(tenant,institution,staff,staff))
                .isInstanceOf(com.edu360.api.exception.BusinessRuleViolationException.class)
                .hasMessageContaining("do not have a check-in");
        verify(jdbc,never()).update(anyString(),any(Object[].class));
    }

    @Test
    @SuppressWarnings({"unchecked","rawtypes"})
    void refusesASecondCheckOutForTheSameInstitutionDay() {
        JdbcTemplate jdbc=org.mockito.Mockito.mock(JdbcTemplate.class);
        StaffAttendancePolicyService policies=policy();
        doReturn("Asia/Kolkata").when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));
        var checkIn=Instant.parse("2026-11-30T02:30:00Z");
        var checkOut=Instant.parse("2026-11-30T10:30:00Z");
        doReturn(List.of(new StaffDailyAttendanceService.DailyRow(checkIn,checkOut,
                LocalDateTime.of(2026,11,30,8,0),LocalDateTime.of(2026,11,30,16,0),"PRESENT",false)))
                .when(jdbc).query(anyString(),any(RowMapper.class),any(Object[].class));

        assertThatThrownBy(() -> new StaffDailyAttendanceService(jdbc,policies)
                .checkOut(tenant,institution,staff,staff))
                .isInstanceOf(com.edu360.api.exception.BusinessRuleViolationException.class)
                .hasMessageContaining("already checked out");
        verify(jdbc,never()).update(anyString(),any(Object[].class));
    }
}
