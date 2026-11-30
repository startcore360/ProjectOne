package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PayrollCalculationServiceTest {
    private final PayrollCalculationService service = new PayrollCalculationService();

    @Test
    @DisplayName("Half-day attendance pays half the scheduled day and calculates the remaining loss of pay")
    void halfDayIsCountedAsHalfPaidDay() {
        var result = service.calculate(input(30, 30, 10, 1, 0));
        assertEquals(new BigDecimal("19.50"), result.paidDays());
        assertEquals(new BigDecimal("10.50"), result.lossOfPayDays());
    }

    @Test
    @DisplayName("Daily loss-of-pay rate rounds monthly recurring gross to the nearest rupee before multiplying")
    void dailyRateUsesHalfUpRupeeRounding() {
        var result = service.calculate(input(31, 31, 30, 0, 0));
        assertEquals(new BigDecimal("323"), result.roundedDailyLossRate());
    }

    @Test
    @DisplayName("Mid-month joiner receives only the working-day fraction after the effective joining date")
    void proratesPartialMonthJoiner() {
        var result = service.calculate(input(22, 11, 11, 0, 0));
        assertEquals(new BigDecimal("5000.00"), result.gross());
        assertEquals(new BigDecimal("0.00"), result.lossOfPayDays());
    }

    @Test
    @DisplayName("Zero attendance in an eligible month produces full loss of pay and zero net")
    void zeroAttendanceProducesNoNetPay() {
        var result = service.calculate(input(22, 22, 0, 0, 0));
        assertEquals(new BigDecimal("22"), result.lossOfPayDays());
        assertEquals(new BigDecimal("0.00"), result.net());
    }

    @Test
    @DisplayName("Paid leave counts as paid time and is not deducted as loss of pay")
    void paidLeaveIsNotLossOfPay() {
        var result = service.calculate(input(22, 22, 18, 0, 4));
        assertEquals(new BigDecimal("0"), result.lossOfPayDays());
        assertEquals(new BigDecimal("10000.00"), result.net());
    }

    @Test
    @DisplayName("Rejects attendance days that exceed the eligible working days")
    void rejectsImpossibleAttendance() {
        assertThrows(IllegalArgumentException.class, () -> service.calculate(input(22, 10, 11, 0, 0)));
    }

    private PayrollCalculationService.PayrollInput input(int working, int eligible, int present, int half, int leave) {
        return new PayrollCalculationService.PayrollInput(new BigDecimal("10000.00"),
                List.of(), List.of(), working, eligible, present, half, leave,
                BigDecimal.ZERO, BigDecimal.ZERO);
    }
}
