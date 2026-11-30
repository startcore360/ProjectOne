package com.edu360.api.payroll;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Indian digit grouping with whole-rupee display. */
public final class RupeeFormat {
    private RupeeFormat() {}

    public static String format(BigDecimal amount) {
        BigDecimal whole = amount == null ? BigDecimal.ZERO : amount.setScale(0, RoundingMode.HALF_UP);
        DecimalFormat format = new DecimalFormat("#,##,##0", DecimalFormatSymbols.getInstance(Locale.forLanguageTag("en-IN")));
        return "₹" + format.format(whole);
    }

    public static String formatForPdf(BigDecimal amount) {
        BigDecimal whole = amount == null ? BigDecimal.ZERO : amount.setScale(0, RoundingMode.HALF_UP);
        DecimalFormat format = new DecimalFormat("#,##,##0", DecimalFormatSymbols.getInstance(Locale.forLanguageTag("en-IN")));
        return "INR " + format.format(whole);
    }
}
