package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PayrollCalculationServiceTest {
    /** Compares by numeric value: 22 and 22.0 are the same number of days even though their scale differs. */
    private static void assertNumber(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "expected " + expected + " but was " + actual);
    }

    private final PayrollCalculationService service = new PayrollCalculationService();

    @Test
    @DisplayName("Half-day attendance pays half the scheduled day and calculates the remaining loss of pay")
    void halfDayIsCountedAsHalfPaidDay() {
        var result = service.calculate(input(30, 30, 10, 1, 0));
        assertNumber("19.50", result.paidDays());
        assertNumber("10.50", result.lossOfPayDays());
    }

    @Test
    @DisplayName("Daily loss-of-pay rate rounds monthly recurring gross to the nearest rupee before multiplying")
    void dailyRateUsesHalfUpRupeeRounding() {
        var result = service.calculate(input(31, 31, 30, 0, 0));
        assertNumber("323", result.roundedDailyLossRate());
    }

    @Test
    @DisplayName("Mid-month joiner receives only the working-day fraction after the effective joining date")
    void proratesPartialMonthJoiner() {
        var result = service.calculate(input(22, 11, 11, 0, 0));
        assertNumber("5000.00", result.gross());
        assertNumber("0.00", result.lossOfPayDays());
    }

    @Test
    @DisplayName("Zero attendance in an eligible month produces full loss of pay and zero net")
    void zeroAttendanceProducesNoNetPay() {
        var result = service.calculate(input(22, 22, 0, 0, 0));
        assertNumber("22", result.lossOfPayDays());
        assertNumber("0.00", result.net());
    }

    @Test
    @DisplayName("Paid leave counts as paid time and is not deducted as loss of pay")
    void paidLeaveIsNotLossOfPay() {
        var result = service.calculate(input(22, 22, 18, 0, 4));
        assertNumber("0", result.lossOfPayDays());
        assertNumber("10000.00", result.net());
    }

    @Test
    @DisplayName("Zero attendance does not also charge statutory deductions on unpaid days")
    void zeroAttendanceDoesNotDoubleDeductComponents() {
        var input = new PayrollCalculationService.PayrollInput(new BigDecimal("10000.00"),
                List.of(), List.of(new PayrollCalculationService.SalaryComponent(new BigDecimal("1000"), false)),
                22, 22, 0, 0, 0, BigDecimal.ZERO, BigDecimal.ZERO);
        var result = service.calculate(input);
        assertNumber("0.00", result.componentDeductions());
        assertNumber("10000.00", result.lossOfPayAmount());
        assertNumber("0.00", result.net());
    }

    @Test
    @DisplayName("Configured deductions cannot create a negative net payment")
    void rejectsDeductionsAboveGross() {
        var input = new PayrollCalculationService.PayrollInput(new BigDecimal("10000.00"),
                List.of(), List.of(new PayrollCalculationService.SalaryComponent(new BigDecimal("15000"), false)),
                22, 22, 22, 0, 0, BigDecimal.ZERO, BigDecimal.ZERO);
        assertThrows(IllegalArgumentException.class, () -> service.calculate(input));
    }

    @Test
    @DisplayName("Rejects attendance days that exceed the eligible working days")
    void rejectsImpossibleAttendance() {
        assertThrows(IllegalArgumentException.class, () -> service.calculate(input(22, 10, 11, 0, 0)));
    }

    @Test
    @DisplayName("Half-day unpaid leave remains fractional when splitting paid leave from C5 leave data")
    void preservesFractionalPaidLeave() {
        var result = service.calculate(new PayrollCalculationService.PayrollInput(
                new BigDecimal("10000.00"), List.of(), List.of(), 22, 22,
                18, 0, new BigDecimal("3.5"), BigDecimal.ZERO, BigDecimal.ZERO));
        assertNumber("21.50", result.paidDays());
        assertNumber("0.50", result.lossOfPayDays());
    }

    @Test
    @DisplayName("Rejects a recovery or deduction total that would create negative take-home pay")
    void rejectsRecoveryAboveGross() {
        var input = new PayrollCalculationService.PayrollInput(new BigDecimal("1000.00"),
                List.of(), List.of(), 22, 22, 22, 0, 0,
                BigDecimal.ZERO, new BigDecimal("1200.00"));
        assertThrows(IllegalArgumentException.class, () -> service.calculate(input));
    }

    private PayrollCalculationService.PayrollInput input(int working, int eligible, int present, int half, int leave) {
        return new PayrollCalculationService.PayrollInput(new BigDecimal("10000.00"),
                List.of(), List.of(), working, eligible, present, half, leave,
                BigDecimal.ZERO, BigDecimal.ZERO);
    }
}
