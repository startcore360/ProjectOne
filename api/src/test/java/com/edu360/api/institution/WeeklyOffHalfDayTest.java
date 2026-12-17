package com.edu360.api.institution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.institution.dto.WeeklyOffRuleRequest;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;

@ExtendWith(MockitoExtension.class)
class WeeklyOffHalfDayTest {

    @Mock private WeeklyOffRuleRepository repository;
    @Mock private PermissionEvaluatorService permissions;

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID INSTITUTION = UUID.randomUUID();
    private final RbacPrincipal principal = new RbacPrincipal(TENANT, UUID.randomUUID());

    private WeeklyOffRuleService service() {
        return new WeeklyOffRuleService(repository, permissions);
    }

    private WeeklyOffRule rule() {
        WeeklyOffRule rule = new WeeklyOffRule();
        rule.setWeeklyOffRuleId(UUID.randomUUID());
        rule.setTenantId(TENANT);
        rule.setInstitutionId(INSTITUTION);
        rule.setDayOfWeek((short) 6);
        rule.setOccurrence("ALL");
        rule.setEffectiveFrom(LocalDate.of(2026, 6, 1));
        return rule;
    }

    @Test
    void aSaturdayCanBeSavedAsAHalfDay() {
        when(repository.save(any(WeeklyOffRule.class))).thenAnswer(i -> i.getArgument(0));
        var response = service().setRule(principal,
                new WeeklyOffRuleRequest(INSTITUTION, (short) 6, "ALL", "HALF_DAY", LocalDate.of(2026, 6, 1), null));
        assertThat(response.dayType()).isEqualTo("HALF_DAY");
    }

    @Test
    void aRuleWithNoKindStaysAFullDayOff() {
        when(repository.save(any(WeeklyOffRule.class))).thenAnswer(i -> i.getArgument(0));
        var response = service().setRule(principal, new WeeklyOffRuleRequest(INSTITUTION, (short) 7, "ALL", LocalDate.of(2026, 6, 1), null));
        assertThat(response.dayType()).isEqualTo("OFF");
    }

    @Test
    void anUnknownKindIsRejected() {
        assertThatThrownBy(() -> service().setRule(principal,
                new WeeklyOffRuleRequest(INSTITUTION, (short) 6, "ALL", "SOMETIMES", LocalDate.of(2026, 6, 1), null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void updateChangesAnOffDayIntoAHalfDay() {
        WeeklyOffRule existing = rule();
        when(repository.findById(existing.getWeeklyOffRuleId())).thenReturn(Optional.of(existing));
        when(repository.save(any(WeeklyOffRule.class))).thenAnswer(i -> i.getArgument(0));
        var response = service().updateRule(principal, existing.getWeeklyOffRuleId(),
                new WeeklyOffRuleRequest(INSTITUTION, (short) 6, "ALL", "HALF_DAY", LocalDate.of(2026, 6, 1), null));
        assertThat(response.dayType()).isEqualTo("HALF_DAY");
    }

    @Test
    void deleteRemovesTheRule() {
        WeeklyOffRule existing = rule();
        when(repository.findById(existing.getWeeklyOffRuleId())).thenReturn(Optional.of(existing));
        service().deleteRule(principal, existing.getWeeklyOffRuleId());
        verify(repository).delete(existing);
    }

    @Test
    void aRuleOfAnotherSchoolCannotBeChanged() {
        WeeklyOffRule other = rule();
        other.setTenantId(UUID.randomUUID());
        when(repository.findById(other.getWeeklyOffRuleId())).thenReturn(Optional.of(other));
        assertThatThrownBy(() -> service().deleteRule(principal, other.getWeeklyOffRuleId()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void aHalfDayKeepsHowManyPeriodsRun() {
        when(repository.save(any(WeeklyOffRule.class))).thenAnswer(i -> i.getArgument(0));
        var response = service().setRule(principal,
                new WeeklyOffRuleRequest(INSTITUTION, (short) 6, "ALL", "HALF_DAY", (short) 4, LocalDate.of(2026, 6, 1), null));
        assertThat(response.halfDayPeriods()).isEqualTo((short) 4);
    }

    @Test
    void aDayOffNeverCarriesAPeriodCount() {
        when(repository.save(any(WeeklyOffRule.class))).thenAnswer(i -> i.getArgument(0));
        var response = service().setRule(principal,
                new WeeklyOffRuleRequest(INSTITUTION, (short) 7, "ALL", "OFF", (short) 4, LocalDate.of(2026, 6, 1), null));
        assertThat(response.halfDayPeriods()).isNull();
    }

    @Test
    void aHalfDayCannotHoldNoPeriods() {
        assertThatThrownBy(() -> service().setRule(principal,
                new WeeklyOffRuleRequest(INSTITUTION, (short) 6, "ALL", "HALF_DAY", (short) 0, LocalDate.of(2026, 6, 1), null)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
