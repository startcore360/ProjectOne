package com.edu360.api.attendance;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

class StaffAttendancePolicyServiceTest {
    private StaffAttendancePolicyService.PolicyRequest valid() {
        return new StaffAttendancePolicyService.PolicyRequest(5,10,180,360,List.of(7),true,
                LocalDate.of(2026,11,7),LocalTime.of(8,0),LocalTime.of(16,0),"Asia/Kolkata");
    }

    @Test
    void acceptsValidInstitutionOverrideAndAlternateSaturdayAnchor() {
        assertThatCode(() -> StaffAttendancePolicyService.validate(valid())).doesNotThrowAnyException();
    }

    @Test
    void rejectsNonSaturdayAnchorAndInvalidThresholdBoundaries() {
        var nonSaturday = valid();
        assertThatThrownBy(() -> StaffAttendancePolicyService.validate(
                new StaffAttendancePolicyService.PolicyRequest(5,10,180,360,List.of(7),true,
                        LocalDate.of(2026,11,8),LocalTime.of(8,0),LocalTime.of(16,0),"Asia/Kolkata")))
                .isInstanceOf(com.edu360.api.exception.BusinessRuleViolationException.class);
        assertThatThrownBy(() -> StaffAttendancePolicyService.validate(
                new StaffAttendancePolicyService.PolicyRequest(5,10,361,360,List.of(7),false,
                        null,LocalTime.of(8,0),LocalTime.of(16,0),"Asia/Kolkata")))
                .isInstanceOf(com.edu360.api.exception.BusinessRuleViolationException.class);
    }

    @Test
    void rejectsDuplicateWeeklyOffDaysAndInvalidTimezone() {
        assertThatThrownBy(() -> StaffAttendancePolicyService.validate(
                new StaffAttendancePolicyService.PolicyRequest(5,10,180,360,List.of(7,7),false,
                        null,LocalTime.of(8,0),LocalTime.of(16,0),"Asia/Kolkata")))
                .isInstanceOf(com.edu360.api.exception.BusinessRuleViolationException.class);
        assertThatThrownBy(() -> StaffAttendancePolicyService.validate(
                new StaffAttendancePolicyService.PolicyRequest(5,10,180,360,List.of(7),false,
                        null,LocalTime.of(8,0),LocalTime.of(16,0),"Not/AZone")))
                .isInstanceOf(com.edu360.api.exception.BusinessRuleViolationException.class);
    }
}
