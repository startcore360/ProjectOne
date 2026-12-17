package com.edu360.api.selfservice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.edu360.api.exception.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class StaffLeavePolicyServiceTest {

    @Test
    void missingStaffCategoryRequiresAdminToSetItFirst() {
        BusinessRuleViolationException error = assertThrows(BusinessRuleViolationException.class,
                () -> StaffLeavePolicyService.requireStaffCategory(null));
        assertEquals("STAFF_CATEGORY_REQUIRED", error.getErrorCode());
    }

    @Test
    void explicitStaffCategoryIsNormalizedWithoutDesignationInference() {
        assertEquals("TEACHING", StaffLeavePolicyService.requireStaffCategory(" teaching "));
        assertEquals("CONTRACT", StaffLeavePolicyService.requireStaffCategory("contract"));
    }

    @Test
    void documentIsNotRequiredWhenDaysEqualConfiguredThreshold() {
        assertEquals(false, StaffLeavePolicyService.documentRequired(
                new BigDecimal("2.0"), new BigDecimal("2.0")));
    }

    @Test
    void documentIsRequiredOnlyWhenDaysExceedConfiguredThreshold() {
        assertEquals(true, StaffLeavePolicyService.documentRequired(
                new BigDecimal("2.5"), new BigDecimal("2.0")));
    }

    @Test
    void documentIsNotRequiredWhenPolicyHasNoThreshold() {
        assertEquals(false, StaffLeavePolicyService.documentRequired(
                new BigDecimal("12.0"), null));
    }

    @Test
    void monthlyAccrualIsProratedForMidMonthJoiner() {
        BigDecimal credit = StaffLeavePolicyService.prorate(
                new BigDecimal("1.0"), LocalDate.of(2026, 3, 16),
                LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31));
        assertEquals(new BigDecimal("0.5"), credit);
    }

    @Test
    void yearlyEntitlementIsProratedForMidYearJoiner() {
        BigDecimal credit = StaffLeavePolicyService.prorate(
                new BigDecimal("12.0"), LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));
        assertEquals(new BigDecimal("6.0"), credit);
    }

    @Test
    void joinerAfterTheCreditPeriodReceivesNoCredit() {
        BigDecimal credit = StaffLeavePolicyService.prorate(
                new BigDecimal("12.0"), LocalDate.of(2027, 1, 1),
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));
        assertEquals(new BigDecimal("0.0"), credit);
    }

    @Test
    void carryForwardIsCappedByPolicyLimit() {
        assertEquals(new BigDecimal("30.0"), StaffLeavePolicyService.carryForwardAmount(
                new BigDecimal("42.0"), new BigDecimal("30.0")));
    }

    @Test
    void carryForwardDoesNotCreditNegativeOrZeroAvailableDays() {
        assertEquals(new BigDecimal("0.0"), StaffLeavePolicyService.carryForwardAmount(
                new BigDecimal("-2.0"), new BigDecimal("30.0")));
        assertEquals(new BigDecimal("0.0"), StaffLeavePolicyService.carryForwardAmount(
                new BigDecimal("4.0"), BigDecimal.ZERO));
    }

    @Test
    void halfDayRequestIsRejectedWhenPolicyDisallowsIt() {
        assertThrows(BusinessRuleViolationException.class,
                () -> StaffLeavePolicyService.validateHalfDayPolicy(false, true));
    }

    @Test
    void halfDayRequestIsAcceptedWhenPolicyAllowsIt() {
        StaffLeavePolicyService.validateHalfDayPolicy(true, true);
    }

    @Test
    void negativeBalancePolicyDoesNotConvertShortageToUnpaidLeave() {
        assertEquals(new BigDecimal("0.0"), StaffLeavePolicyService.lossOfPayDays(
                new BigDecimal("3.0"), new BigDecimal("0.5"), true, false));
    }

    @Test
    void disallowedNegativeBalanceUsesOnlyAvailableDaysAsPaidLeave() {
        assertEquals(new BigDecimal("2.5"), StaffLeavePolicyService.lossOfPayDays(
                new BigDecimal("3.0"), new BigDecimal("0.5"), false, false));
    }
}
