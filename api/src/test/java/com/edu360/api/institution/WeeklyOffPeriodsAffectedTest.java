package com.edu360.api.institution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.edu360.api.rbac.PermissionEvaluatorService;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** A weekly-off rule reports how many existing timetable periods it now rules out (kept, never deleted). */
class WeeklyOffPeriodsAffectedTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final WeeklyOffRuleService service =
            new WeeklyOffRuleService(mock(WeeklyOffRuleRepository.class), mock(PermissionEvaluatorService.class));

    {
        service.setJdbcTemplate(jdbc);
    }

    private static WeeklyOffRule rule(int day, String occurrence, String dayType, Integer halfDayPeriods) {
        WeeklyOffRule rule = new WeeklyOffRule();
        rule.setTenantId(UUID.randomUUID());
        rule.setInstitutionId(UUID.randomUUID());
        rule.setDayOfWeek((short) day);
        rule.setOccurrence(occurrence);
        rule.setDayType(dayType);
        rule.setHalfDayPeriods(halfDayPeriods == null ? null : halfDayPeriods.shortValue());
        rule.setEffectiveFrom(LocalDate.of(2026, 1, 1));
        return rule;
    }

    @Test
    void anEveryWeekOffDayCountsAllItsPeriods() {
        WeeklyOffRule sunday = rule(7, "ALL", "OFF", null);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(sunday.getTenantId()), eq(sunday.getInstitutionId()),
                eq((short) 7), eq(1))).thenReturn(3);
        assertThat(service.periodsAffected(sunday)).isEqualTo(3);
    }

    @Test
    void aHalfDayCountsOnlyPeriodsAfterItsLastOne() {
        WeeklyOffRule saturday = rule(6, "ALL", "HALF_DAY", 5);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(saturday.getTenantId()), eq(saturday.getInstitutionId()),
                eq((short) 6), eq(6))).thenReturn(2);
        assertThat(service.periodsAffected(saturday)).isEqualTo(2);
        verify(jdbc).queryForObject(anyString(), eq(Integer.class), eq(saturday.getTenantId()), eq(saturday.getInstitutionId()),
                eq((short) 6), eq(6));
    }

    @Test
    void alternateWeekOffsAndOpenHalfDaysRuleOutNothing() {
        assertThat(service.periodsAffected(rule(6, "EVEN", "OFF", null))).isZero();
        assertThat(service.periodsAffected(rule(6, "ALL", "HALF_DAY", null))).isZero();
        verifyNoInteractions(jdbc);
    }
}
