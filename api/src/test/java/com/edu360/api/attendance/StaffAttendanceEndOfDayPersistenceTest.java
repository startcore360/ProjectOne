package com.edu360.api.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;

class StaffAttendanceEndOfDayPersistenceTest {
    @Test
    @SuppressWarnings({"unchecked","rawtypes"})
    void repeatedPastDateMaterializationFinalizesOnceAndLeavesExistingRowUntouched() {
        JdbcTemplate jdbc=org.mockito.Mockito.mock(JdbcTemplate.class);
        StaffAttendancePolicyService policies=org.mockito.Mockito.mock(StaffAttendancePolicyService.class);
        UUID tenant=UUID.randomUUID(), institution=UUID.randomUUID(), staff=UUID.randomUUID();
        LocalDate day=LocalDate.of(2026,11,30);
        ZoneId zone=ZoneId.of("Asia/Kolkata");
        var policy=new StaffAttendancePolicyService.Policy(5,10,180,360,List.of(7),false,null,
                LocalTime.of(8,0),LocalTime.of(16,0),"Asia/Kolkata");
        when(policies.get(tenant,institution,staff,day)).thenReturn(policy);
        when(policies.isHoliday(tenant,institution,day)).thenReturn(false);
        when(policies.hasApprovedLeave(tenant,institution,staff,day)).thenReturn(false);
        doReturn(List.of(staff)).when(jdbc).query(anyString(),any(RowMapper.class),any(Object[].class));
        doReturn(null).when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));
        doReturn(0,1,0,0).when(jdbc).update(anyString(),any(Object[].class));

        var job=new StaffAttendanceEndOfDayJob(jdbc,policies);
        var institutionZone=new StaffAttendanceEndOfDayJob.InstitutionZone(tenant,institution,zone.getId());
        Instant afterShift=day.atTime(18,0).atZone(zone).toInstant();
        UUID systemActor=UUID.randomUUID();
        int[] first=job.materializeInstitutionDay(institutionZone,day,afterShift,zone,systemActor);
        int[] retry=job.materializeInstitutionDay(institutionZone,day,afterShift,zone,systemActor);

        assertThat(first).containsExactly(1,0,0);
        assertThat(retry).containsExactly(0,0,1);
        ArgumentCaptor<String> sql=ArgumentCaptor.forClass(String.class);
        verify(jdbc,times(4)).update(sql.capture(),any(Object[].class));
        assertThat(sql.getAllValues().get(0)).contains("is_finalized=false");
        assertThat(sql.getAllValues().get(1)).contains("ON CONFLICT (tenant_id,staff_user_id,attendance_date) DO NOTHING");
    }
}
