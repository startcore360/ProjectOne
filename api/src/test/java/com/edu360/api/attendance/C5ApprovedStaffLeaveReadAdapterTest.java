package com.edu360.api.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.edu360.api.institution.StaffProfile;
import com.edu360.api.institution.StaffProfileRepository;
import com.edu360.api.selfservice.StaffLeaveReadPort;

class C5ApprovedStaffLeaveReadAdapterTest {
    @Test
    void usesC5ApprovedLeaveReadPortForTheStaffProfileAndInstitutionDay() {
        UUID tenant=UUID.randomUUID(), institution=UUID.randomUUID(), user=UUID.randomUUID(), profileId=UUID.randomUUID();
        LocalDate day=LocalDate.of(2026,11,30);
        StaffProfileRepository profiles=mock(StaffProfileRepository.class);
        StaffProfile profile=mock(StaffProfile.class);
        when(profile.getStaffProfileId()).thenReturn(profileId);
        when(profiles.findByIdTenantIdAndUserAccountId(tenant,user)).thenReturn(Optional.of(profile));
        StaffLeaveReadPort leave=mock(StaffLeaveReadPort.class);
        when(leave.approvedLeavePeriods(tenant,institution,day,day)).thenReturn(
                List.of(new StaffLeaveReadPort.ApprovedLeavePeriod(profileId,day,day)));

        var adapter=new C5ApprovedStaffLeaveReadAdapter(leave,profiles);
        assertThat(adapter.hasApprovedLeave(tenant,institution,user,day)).isTrue();
    }

    @Test
    void doesNotInventApprovedLeaveWhenC5HasNoMatchingApprovedPeriod() {
        UUID tenant=UUID.randomUUID(), institution=UUID.randomUUID(), user=UUID.randomUUID(), profileId=UUID.randomUUID();
        LocalDate day=LocalDate.of(2026,11,30);
        StaffProfileRepository profiles=mock(StaffProfileRepository.class);
        StaffProfile profile=mock(StaffProfile.class);
        when(profile.getStaffProfileId()).thenReturn(profileId);
        when(profiles.findByIdTenantIdAndUserAccountId(tenant,user)).thenReturn(Optional.of(profile));
        StaffLeaveReadPort leave=mock(StaffLeaveReadPort.class);
        when(leave.approvedLeavePeriods(tenant,institution,day,day)).thenReturn(List.of());

        assertThat(new C5ApprovedStaffLeaveReadAdapter(leave,profiles)
                .hasApprovedLeave(tenant,institution,user,day)).isFalse();
    }
}
