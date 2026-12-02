package com.edu360.api.payroll;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Indian digit grouping with whole-rupee display (for example 1,23,456).
 *
 * WHY hand-written: java.text.DecimalFormat only supports one repeating group size, so the
 * pattern "#,##,##0" prints 123,456. Indian grouping is "last three digits, then pairs", which
 * needs its own small routine.
 */
public final class RupeeFormat {
    private RupeeFormat() {}

    public static String format(BigDecimal amount) {
        return "₹" + group(amount);
    }

    public static String formatForPdf(BigDecimal amount) {
        return "INR " + group(amount);
    }

    private static String group(BigDecimal amount) {
        BigDecimal whole = amount == null ? BigDecimal.ZERO : amount.setScale(0, RoundingMode.HALF_UP);
        String digits = whole.abs().toPlainString();
        String out;
        if (digits.length() <= 3) {
            out = digits;
        } else {
            String lastThree = digits.substring(digits.length() - 3);
            String rest = digits.substring(0, digits.length() - 3);
            StringBuilder grouped = new StringBuilder();
            for (int i = 0; i < rest.length(); i++) {
                // A comma goes before this digit when an even number of digits remain before the last three.
                if (i > 0 && (rest.length() - i) % 2 == 0) grouped.append(',');
                grouped.append(rest.charAt(i));
            }
            out = grouped + "," + lastThree;
        }
        return whole.signum() < 0 ? "-" + out : out;
    }
}
