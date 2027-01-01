package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** UD-61: a scholarship is split evenly over the unpaid instalments, to the paisa. */
class ScholarshipSplitTest {
    private static final UUID TUITION = new UUID(0, 1), LAB = new UUID(0, 2);

    private static BigDecimal rs(String value) { return new BigDecimal(value); }
    private static List<BigDecimal> all(String... values) { return Arrays.stream(values).map(BigDecimal::new).toList(); }
    private static BigDecimal sum(List<BigDecimal> values) { return values.stream().reduce(BigDecimal.ZERO, BigDecimal::add); }

    private static ScholarshipFees.Instalment instalment(String status, String tuition, String lab, String netDue, boolean open) {
        Map<UUID, BigDecimal> items = new LinkedHashMap<>();
        items.put(TUITION, rs(tuition));
        items.put(LAB, rs(lab));
        return new ScholarshipFees.Instalment(UUID.randomUUID(), new UUID(0, 9), status, rs(tuition).add(rs(lab)),
                rs(netDue), open, items, Map.of());
    }
    private static ScholarshipFees.StudentFees fees(ScholarshipFees.Instalment... instalments) {
        return new ScholarshipFees.StudentFees(true, List.of(instalments));
    }

    @Test
    void aHundredOverThreeInstalmentsAddsUpExactly() {
        assertThat(ScholarshipSplit.even(rs("100"), all("500", "500", "500"))).containsExactly(rs("33.34"), rs("33.33"), rs("33.33"));
    }

    @Test
    void aShareThatDoesNotFitMovesToTheOthers() {
        assertThat(ScholarshipSplit.even(rs("900"), all("100", "1000", "1000"))).containsExactly(rs("100.00"), rs("400.00"), rs("400.00"));
        assertThat(ScholarshipSplit.even(rs("900"), all("100", "200"))).containsExactly(rs("100.00"), rs("200.00"));
        assertThat(ScholarshipSplit.even(rs("900"), List.of())).isEmpty();
    }

    @Test
    void theSplitIsExactAndNeverAboveALimitForAnyAmounts() {
        Random random = new Random(7);
        for (int round = 0; round < 3000; round++) {
            List<BigDecimal> limits = new ArrayList<>();
            for (int i = 0; i < 1 + random.nextInt(12); i++) limits.add(BigDecimal.valueOf(random.nextInt(100_000), 2));
            BigDecimal award = BigDecimal.valueOf(1 + random.nextInt(600_000), 2);
            List<BigDecimal> shares = ScholarshipSplit.even(award, limits);
            assertThat(sum(shares)).isEqualByComparingTo(award.min(sum(limits)));
            for (int i = 0; i < limits.size(); i++) {
                assertThat(shares.get(i)).isBetween(BigDecimal.ZERO, limits.get(i));
            }
        }
    }

    @Test
    void paidAndPaymentOpenInstalmentsAreSkipped() {
        ScholarshipFees.Plan plan = ScholarshipFees.plan(rs("300"), null, fees(
                instalment("PAID", "80", "20", "0", false),
                instalment("UNPAID", "80", "20", "100", true),
                instalment("UNPAID", "80", "20", "100", false)), false);
        assertThat(plan.parts()).extracting(ScholarshipFees.Part::amount).containsExactly(rs("80.00"), rs("20.00"));
        assertThat(plan.applied()).isEqualByComparingTo("100");
        assertThat(plan.unused()).isEqualByComparingTo("200");
        assertThat(plan.unusedReason()).isEqualTo("ONLINE_PAYMENT_OPEN");
    }

    @Test
    void aSchemeForOneItemOnlyTouchesThatItem() {
        ScholarshipFees.StudentFees fees = fees(instalment("UNPAID", "80", "20", "100", false), instalment("UNPAID", "80", "20", "100", false));
        assertThat(ScholarshipFees.amount("PERCENT", rs("50"), LAB, fees)).isEqualByComparingTo("20");
        ScholarshipFees.Plan plan = ScholarshipFees.plan(rs("70"), LAB, fees, false);
        assertThat(plan.applied()).isEqualByComparingTo("40");
        assertThat(plan.parts()).allMatch(part -> part.feeHeadId().equals(LAB));
        assertThat(plan.unusedReason()).isEqualTo("DUES_TOO_SMALL");
    }

    @Test
    void aLateFeeIsNotPaidByAScholarship() {
        ScholarshipFees.Plan plan = ScholarshipFees.plan(rs("150"), null, fees(instalment("UNPAID", "80", "20", "130", false)), false);
        assertThat(plan.applied()).isEqualByComparingTo("100");
    }

    @Test
    void theReasonSaysWhyNothingWasUsed() {
        ScholarshipFees.StudentFees unpaid = fees(instalment("UNPAID", "80", "20", "100", false));
        assertThat(ScholarshipFees.plan(rs("10"), null, unpaid, true).unusedReason()).isEqualTo("STUDENT_LEFT");
        assertThat(ScholarshipFees.plan(rs("10"), null, ScholarshipFees.StudentFees.NONE, false).unusedReason()).isEqualTo("NO_FEES");
        assertThat(ScholarshipFees.plan(rs("10"), null, fees(instalment("PAID", "80", "20", "0", false)), false).unusedReason()).isEqualTo("ALL_PAID");
        assertThat(ScholarshipFees.plan(rs("10"), null, new ScholarshipFees.StudentFees(false, unpaid.instalments()), false).unusedReason())
                .isEqualTo("ACCOUNT_CLOSED");
        assertThat(ScholarshipFees.plan(rs("10"), null, unpaid, false).unusedReason()).isNull();
    }
}
