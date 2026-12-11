package com.edu360.api.attendance;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import com.edu360.api.exception.BusinessRuleViolationException;

class StaffAttendanceLocationSettingsTest {
    @Test
    void acceptsValidInstitutionGpsLocationSettings() {
        var request = new StaffAttendancePolicyService.LocationSettingsRequest(
                new BigDecimal("12.971600"), new BigDecimal("77.594600"), 200, 50, "Asia/Kolkata", 180);
        assertThatCode(() -> StaffAttendancePolicyService.validateLocation(request)).doesNotThrowAnyException();
    }

    @Test
    void rejectsCoordinatesOutsideLatitudeAndLongitudeBounds() {
        var badLatitude = new StaffAttendancePolicyService.LocationSettingsRequest(
                new BigDecimal("91"), new BigDecimal("77.594600"), 200, 50, "Asia/Kolkata", 180);
        var badLongitude = new StaffAttendancePolicyService.LocationSettingsRequest(
                new BigDecimal("12.971600"), new BigDecimal("181"), 200, 50, "Asia/Kolkata", 180);
        assertThatThrownBy(() -> StaffAttendancePolicyService.validateLocation(badLatitude))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> StaffAttendancePolicyService.validateLocation(badLongitude))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void rejectsMissingTimezoneOrNonPositiveGeofenceAndRetentionValues() {
        var missingTimezone = new StaffAttendancePolicyService.LocationSettingsRequest(
                BigDecimal.ZERO, BigDecimal.ZERO, 200, 50, " ", 180);
        var badRadius = new StaffAttendancePolicyService.LocationSettingsRequest(
                BigDecimal.ZERO, BigDecimal.ZERO, 0, 50, "Asia/Kolkata", 180);
        var badRetention = new StaffAttendancePolicyService.LocationSettingsRequest(
                BigDecimal.ZERO, BigDecimal.ZERO, 200, 50, "Asia/Kolkata", 0);
        assertThatThrownBy(() -> StaffAttendancePolicyService.validateLocation(missingTimezone))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> StaffAttendancePolicyService.validateLocation(badRadius))
                .isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> StaffAttendancePolicyService.validateLocation(badRetention))
                .isInstanceOf(BusinessRuleViolationException.class);
    }
}
