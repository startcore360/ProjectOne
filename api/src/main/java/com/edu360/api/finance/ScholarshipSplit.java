package com.edu360.api.finance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Splits one scholarship evenly over the unpaid instalments of a student (UD-61).
 *
 * WHAT: gives one amount per instalment. HOW: works in paise. Every instalment gets the same share. An instalment
 * that cannot take its share is filled up to its limit, and the rest is shared again over the others. The paise that
 * cannot be divided go to the earliest instalments, one each.
 * WHY: no instalment may go below zero, and the parts must add up to the scholarship to the paisa. When all limits
 * together are lower than the scholarship, the parts add up to the limits and the caller shows the rest as unused.
 */
final class ScholarshipSplit {
    private ScholarshipSplit() {}

    /** One amount per limit, in the same order. A limit of zero or less gets zero. */
    static List<BigDecimal> even(BigDecimal award, List<BigDecimal> limits) {
        long left = paise(award);
        long[] limit = limits.stream().mapToLong(ScholarshipSplit::paise).toArray();
        long[] result = new long[limit.length];
        List<Integer> open = new ArrayList<>();
        for (int i = 0; i < limit.length; i++) if (limit[i] > 0) open.add(i);
        while (left > 0 && !open.isEmpty()) {
            long share = left / open.size();
            List<Integer> full = open.stream().filter(i -> limit[i] <= share).toList();
            if (full.isEmpty()) {
                // Every open limit is higher than the share, so each can also take one paisa more.
                long extra = left % open.size();
                for (int i : open) result[i] = share + (extra-- > 0 ? 1 : 0);
                break;
            }
            for (int i : full) {
                result[i] = limit[i];
                left -= limit[i];
            }
            open.removeAll(full);
        }
        return Arrays.stream(result).mapToObj(value -> BigDecimal.valueOf(value, 2)).toList();
    }

    private static long paise(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).unscaledValue().longValueExact();
    }
}
