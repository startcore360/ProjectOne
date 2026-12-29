package com.edu360.api.finance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Splits the instalments of a fee structure over its fee heads, for the ledger charges.
 *
 * WHAT: gives one amount per instalment and fee head. HOW: works in paise. Each instalment is shared out in
 * proportion to what is still left of every head, and the paise lost by rounding go to the heads with the most left.
 * WHY: both totals must be exact: the shares of an instalment add up to that instalment, and over the year the
 * shares of a head add up to that head.
 */
final class FeeHeadSplit {
    private FeeHeadSplit() {}

    /** Result: one row per instalment, one column per head. All amounts are zero or more, with two decimals. */
    static List<List<BigDecimal>> split(List<BigDecimal> headAmounts, List<BigDecimal> installmentAmounts) {
        long[] left = paise(headAmounts);
        long[] installments = paise(installmentAmounts);
        long total = Arrays.stream(installments).sum();
        // Only when the two totals differ (an old structure, or a part-year factor): scale the heads to the billed total.
        if (Arrays.stream(left).sum() != total) left = shares(total, left);
        List<List<BigDecimal>> result = new ArrayList<>();
        for (long installment : installments) {
            long[] row = shares(installment, left);
            for (int i = 0; i < row.length; i++) left[i] -= row[i];
            result.add(Arrays.stream(row).mapToObj(value -> BigDecimal.valueOf(value, 2)).toList());
        }
        return result;
    }

    private static long[] shares(long amount, long[] weights) {
        long total = Arrays.stream(weights).sum();
        if (total <= 0) throw new IllegalArgumentException("The fee heads must have an amount.");
        long[] result = new long[weights.length];
        long given = 0;
        for (int i = 0; i < weights.length; i++) {
            result[i] = BigDecimal.valueOf(amount).multiply(BigDecimal.valueOf(weights[i]))
                    .divide(BigDecimal.valueOf(total), 0, RoundingMode.DOWN).longValueExact();
            given += result[i];
        }
        // Rounding down loses less than one paisa per head, so this loop runs fewer times than there are heads.
        for (; given < amount; given++) {
            int most = 0;
            for (int i = 1; i < weights.length; i++) {
                if (weights[i] - result[i] > weights[most] - result[most]) most = i;
            }
            result[most]++;
        }
        return result;
    }

    private static long[] paise(List<BigDecimal> amounts) {
        return amounts.stream().mapToLong(amount -> amount.setScale(2, RoundingMode.HALF_UP).unscaledValue().longValueExact())
                .toArray();
    }
}
