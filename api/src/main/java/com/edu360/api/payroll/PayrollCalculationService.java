package com.edu360.api.payroll;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import org.springframework.stereotype.Service;

/**
 * Deterministic payroll arithmetic. Data access, attendance and approval are deliberately
 * outside this class. Daily loss-of-pay rate is monthly recurring gross divided by the
 * institution working-day count, rounded to the nearest rupee using HALF_UP.
 *
 * Unpaid off days (UD-59) are days without work that also lose pay. They come off the paid days, one working day's pay
 * each, and stop at zero paid days. So loss of pay is never more than the month's pay and paid + unpaid days still add
 * up to the eligible working days.
 */
@Service
public final class PayrollCalculationService {
    private static final BigDecimal HALF = new BigDecimal("0.5");
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final int MONEY_SCALE = 2;

    public PayrollResult calculate(PayrollInput input) {
        if (input.workingDays() <= 0 || input.eligibleWorkingDays() < 0
                || input.eligibleWorkingDays() > input.workingDays()) {
            throw new IllegalArgumentException("Working days must be positive and eligible days must fit the month.");
        }
        if (input.presentDays() < 0 || input.halfDays() < 0 || input.paidLeaveDays().signum() < 0
                || input.unpaidOffDays().signum() < 0) {
            throw new IllegalArgumentException("Attendance day counts cannot be negative.");
        }

        BigDecimal eligible = BigDecimal.valueOf(input.eligibleWorkingDays());
        BigDecimal paid = BigDecimal.valueOf(input.presentDays())
                .add(BigDecimal.valueOf(input.halfDays()).multiply(HALF))
                .add(input.paidLeaveDays());
        if (paid.compareTo(eligible) > 0) {
            throw new IllegalArgumentException("Present, half-day and paid-leave days exceed eligible working days.");
        }

        BigDecimal unpaidOffDays = input.unpaidOffDays().min(paid);
        paid = paid.subtract(unpaidOffDays);

        BigDecimal proration = eligible.divide(BigDecimal.valueOf(input.workingDays()), 8, RoundingMode.HALF_UP);
        BigDecimal basic = money(input.monthlyBasic().multiply(proration));
        BigDecimal earnings = componentTotal(input.earnings(), input.monthlyBasic(), proration);
        BigDecimal paidProration = paid.divide(BigDecimal.valueOf(input.workingDays()), 8, RoundingMode.HALF_UP);
        BigDecimal deductions = componentTotal(input.deductions(), input.monthlyBasic(), paidProration);
        BigDecimal monthlyRecurringGross = input.monthlyBasic().add(componentTotal(input.earnings(), input.monthlyBasic(), BigDecimal.ONE));
        BigDecimal dailyLossRate = monthlyRecurringGross.divide(BigDecimal.valueOf(input.workingDays()), 0, RoundingMode.HALF_UP);
        BigDecimal lossDays = eligible.subtract(paid);
        BigDecimal gross = money(basic.add(earnings));
        // Rounding the daily rate can make a full-month deduction exceed monthly pay by a rupee or two.
        // Cap loss of pay at this month's gross so zero attendance cannot create negative earnings.
        BigDecimal lossOfPay = money(dailyLossRate.multiply(lossDays)).min(gross);
        BigDecimal totalDeductions = money(deductions.add(lossOfPay).add(input.adjustmentDeductions()));
        BigDecimal totalEarnings = money(input.adjustmentEarnings());
        BigDecimal net = money(gross.add(totalEarnings).subtract(totalDeductions));
        if (net.signum() < 0) throw new IllegalArgumentException("Deductions exceed this month's gross and adjustments; review the salary components and recovery amounts.");

        return new PayrollResult(input.workingDays(), input.eligibleWorkingDays(), paid,
                lossDays, unpaidOffDays, dailyLossRate, basic, gross, deductions, lossOfPay, totalDeductions, totalEarnings, net);
    }

    private static BigDecimal componentTotal(List<SalaryComponent> components, BigDecimal basic, BigDecimal proration) {
        BigDecimal total = ZERO;
        for (SalaryComponent component : components) {
            BigDecimal amount = component.percentageOfBasic()
                    ? basic.multiply(component.value()).divide(new BigDecimal("100"), 8, RoundingMode.HALF_UP)
                    : component.value();
            total = total.add(amount.multiply(proration));
        }
        return money(total);
    }


    private static BigDecimal money(BigDecimal amount) {
        return amount.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    public record SalaryComponent(BigDecimal value, boolean percentageOfBasic) {
        public SalaryComponent {
            if (value == null || value.signum() < 0) throw new IllegalArgumentException("Component value must be zero or greater.");
        }
    }

    public record PayrollInput(BigDecimal monthlyBasic, List<SalaryComponent> earnings,
            List<SalaryComponent> deductions, int workingDays, int eligibleWorkingDays,
            int presentDays, int halfDays, BigDecimal paidLeaveDays, BigDecimal unpaidOffDays,
            BigDecimal adjustmentEarnings, BigDecimal adjustmentDeductions) {
        public PayrollInput {
            if (monthlyBasic == null || monthlyBasic.signum() < 0 || paidLeaveDays == null || unpaidOffDays == null || adjustmentEarnings == null
                    || adjustmentDeductions == null || adjustmentEarnings.signum() < 0
                    || adjustmentDeductions.signum() < 0) {
                throw new IllegalArgumentException("Salary and adjustment amounts must be zero or greater.");
            }
            earnings = List.copyOf(earnings);
            deductions = List.copyOf(deductions);
        }

        public PayrollInput(BigDecimal monthlyBasic, List<SalaryComponent> earnings,
                List<SalaryComponent> deductions, int workingDays, int eligibleWorkingDays,
                int presentDays, int halfDays, int paidLeaveDays,
                BigDecimal adjustmentEarnings, BigDecimal adjustmentDeductions) {
            this(monthlyBasic, earnings, deductions, workingDays, eligibleWorkingDays,
                    presentDays, halfDays, BigDecimal.valueOf(paidLeaveDays), ZERO,
                    adjustmentEarnings, adjustmentDeductions);
        }
    }

    public record PayrollResult(int workingDays, int eligibleWorkingDays, BigDecimal paidDays,
            BigDecimal lossOfPayDays, BigDecimal unpaidOffDays, BigDecimal roundedDailyLossRate, BigDecimal basicAmount, BigDecimal gross,
            BigDecimal componentDeductions, BigDecimal lossOfPayAmount, BigDecimal deductions,
            BigDecimal adjustmentEarnings, BigDecimal net) {}
}
