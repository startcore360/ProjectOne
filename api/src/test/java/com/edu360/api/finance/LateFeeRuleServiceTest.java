package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.finance.LateFeeRuleService.Mode;
import com.edu360.api.finance.LateFeeRuleService.Phase;
import com.edu360.api.finance.LateFeeRuleService.Rule;
import com.edu360.api.finance.LateFeeRuleService.RuleInput;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LateFeeRuleServiceTest {
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 10);

    private static RuleInput input(Integer grace, Mode mode, String amount, String cap, LocalDate start) {
        return new RuleInput(UUID.randomUUID(), grace, mode, amount == null ? null : new BigDecimal(amount),
                cap == null ? null : new BigDecimal(cap), start);
    }

    private static void refused(String field, RuleInput input) {
        assertThatThrownBy(() -> LateFeeRuleService.validated(input, TODAY))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class, e -> assertThat(e.getFieldName()).isEqualTo(field));
    }

    @Test
    void refusesWhatMakesNoSense() {
        refused("calculationMode", input(0, null, "10", null, TODAY));
        refused("effectiveFrom", input(0, Mode.FLAT_DAILY, "10", null, null));
        refused("effectiveFrom", input(0, Mode.FLAT_DAILY, "10", null, TODAY.minusDays(1)));
        refused("effectiveFrom", input(0, Mode.FLAT_DAILY, "10", null, TODAY.plusYears(2).plusDays(1)));
        refused("graceDays", input(-1, Mode.FLAT_DAILY, "10", null, TODAY));
        refused("graceDays", input(366, Mode.FLAT_DAILY, "10", null, TODAY));
        refused("amountOrPercent", input(0, Mode.FLAT_DAILY, null, null, TODAY));
        refused("amountOrPercent", input(0, Mode.FLAT_DAILY, "0", null, TODAY));
        refused("amountOrPercent", input(0, Mode.FLAT_DAILY, "1.005", null, TODAY));
        refused("amountOrPercent", input(0, Mode.PERCENTAGE_MONTHLY, "100.01", null, TODAY));
        refused("capAmount", input(0, Mode.FLAT_DAILY, "10", "0", TODAY));
        refused("capAmount", input(0, Mode.FLAT_DAILY, "10", "9", TODAY));
    }

    @Test
    void todayIsAllowedAndNoLateFeeDropsTheAmounts() {
        assertThat(LateFeeRuleService.validated(input(null, Mode.FLAT_DAILY, "10", null, TODAY), TODAY).graceDays()).isZero();
        RuleInput none = LateFeeRuleService.validated(input(5, Mode.NONE, "10", "50", TODAY), TODAY);
        assertThat(none.amountOrPercent()).isZero();
        assertThat(none.capAmount()).isNull();
    }

    @Test
    void theTimelineShowsWhichRuleCountsForWhichDues() {
        List<Rule> shown = LateFeeRuleService.withPhases(List.of(
                rule(TODAY.plusDays(20), TODAY.plusDays(1)), rule(TODAY.plusDays(10), null), rule(TODAY, null), rule(TODAY.minusDays(30), null),
                rule(TODAY.minusDays(60), TODAY.minusDays(40))), TODAY);
        assertThat(shown).extracting(Rule::phase)
                .containsExactly(Phase.CANCELLED, Phase.PLANNED, Phase.CURRENT, Phase.PAST, Phase.STOPPED);
        assertThat(shown).extracting(Rule::appliesUntil)
                .containsExactly(null, null, TODAY.plusDays(9), TODAY.minusDays(1), TODAY.minusDays(31));
    }

    private static Rule rule(LocalDate start, LocalDate stopped) {
        return new Rule(UUID.randomUUID(), null, 0, Mode.FLAT_DAILY, BigDecimal.TEN, null, start,
                stopped == null ? "ACTIVE" : "RETIRED", stopped, null, null);
    }
}
