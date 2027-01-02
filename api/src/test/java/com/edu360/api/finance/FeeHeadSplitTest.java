package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

class FeeHeadSplitTest {
    private static BigDecimal rupees(String value) { return new BigDecimal(value); }
    private static BigDecimal sum(List<BigDecimal> values) { return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add); }

    @Test
    void sharesAnInstallmentInProportionToTheHeads() {
        assertThat(FeeHeadSplit.split(List.of(rupees("900"), rupees("100")), List.of(rupees("500"), rupees("500"))))
                .containsExactly(List.of(rupees("450.00"), rupees("50.00")), List.of(rupees("450.00"), rupees("50.00")));
    }

    @Test
    void bothTotalsAreExactForAnyAmounts() {
        Random random = new Random(42);
        for (int round = 0; round < 3000; round++) {
            List<BigDecimal> heads = new ArrayList<>();
            for (int i = 0; i <= random.nextInt(8); i++) heads.add(BigDecimal.valueOf(1 + random.nextInt(round % 2 == 0 ? 30 : 9_000_000), 2));
            long left = sum(heads).movePointRight(2).longValueExact();
            List<BigDecimal> installments = new ArrayList<>();
            while (left > 0) {
                long part = installments.size() == 11 ? left : 1 + random.nextLong(left);
                installments.add(BigDecimal.valueOf(part, 2));
                left -= part;
            }
            List<List<BigDecimal>> split = FeeHeadSplit.split(heads, installments);
            for (int i = 0; i < installments.size(); i++) {
                assertThat(sum(split.get(i))).isEqualByComparingTo(installments.get(i));
                assertThat(split.get(i)).allMatch(amount -> amount.signum() >= 0);
            }
            for (int h = 0; h < heads.size(); h++) {
                int head = h;
                assertThat(sum(split.stream().map(row -> row.get(head)).toList())).isEqualByComparingTo(heads.get(h));
            }
        }
    }

    @Test
    void installmentTotalsStayExactWhenTheHeadsAddUpToSomethingElse() {
        List<List<BigDecimal>> split = FeeHeadSplit.split(List.of(rupees("100"), rupees("100"), rupees("100")),
                List.of(rupees("33.33"), rupees("66.67")));
        assertThat(sum(split.get(0))).isEqualByComparingTo("33.33");
        assertThat(sum(split.get(1))).isEqualByComparingTo("66.67");
    }
}
