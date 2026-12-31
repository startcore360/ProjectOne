package com.edu360.api.payroll;

public interface PayslipPdfRenderer {
    byte[] render(PayslipData payslip);

    record PayslipData(String institutionName, String staffName, String staffCode, String month,
            String schoolOrCollegeLabel, java.math.BigDecimal presentDays, java.math.BigDecimal halfDays,
            java.math.BigDecimal paidLeaveDays, java.math.BigDecimal lossOfPayDays,
            java.math.BigDecimal basic, java.math.BigDecimal earnings, java.math.BigDecimal deductions,
            java.math.BigDecimal lossOfPay, java.math.BigDecimal gross, java.math.BigDecimal net,
            java.util.List<Adjustment> adjustments, java.math.BigDecimal unpaidOffDays) {
        public PayslipData { adjustments = adjustments == null ? java.util.List.of() : java.util.List.copyOf(adjustments); }
    }

    record Adjustment(String kind, String reason, java.math.BigDecimal amount) {}
}
