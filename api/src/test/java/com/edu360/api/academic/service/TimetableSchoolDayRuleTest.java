package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** Periods added by hand must respect the weekly pattern: no period on a weekly off, none after a half day's last period. */
class TimetableSchoolDayRuleTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID INSTITUTION = UUID.randomUUID();

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final TimetableService service = new TimetableService(jdbc, mock(PermissionEvaluatorService.class));

    private void rules(Map<String, Object>... rows) {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(rows));
    }

    private static Map<String, Object> rule(String dayType, Integer halfDayPeriods) {
        Map<String, Object> row = new HashMap<>();
        row.put("day_type", dayType);
        row.put("half_day_periods", halfDayPeriods);
        return row;
    }

    @Test
    void aWeeklyOffDayTakesNoPeriod() {
        rules(rule("OFF", null));
        assertThatThrownBy(() -> service.ensureSchoolDay(TENANT, INSTITUTION, 7, 1))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Sunday is a weekly off")
                .extracting("errorCode").isEqualTo("WEEKLY_OFF_DAY");
    }

    @Test
    void aHalfDayTakesOnlyItsFirstPeriods() {
        rules(rule("HALF_DAY", 5));
        assertThatCode(() -> service.ensureSchoolDay(TENANT, INSTITUTION, 6, 5)).doesNotThrowAnyException();
        assertThatThrownBy(() -> service.ensureSchoolDay(TENANT, INSTITUTION, 6, 6))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("only periods 1 to 5")
                .extracting("errorCode").isEqualTo("HALF_DAY_PERIOD_LIMIT");
    }

    @Test
    void aHalfDayWithoutAPeriodCountAndANormalDayAreOpen() {
        rules(rule("HALF_DAY", null));
        assertThatCode(() -> service.ensureSchoolDay(TENANT, INSTITUTION, 6, 8)).doesNotThrowAnyException();
        rules();
        assertThatCode(() -> service.ensureSchoolDay(TENANT, INSTITUTION, 1, 8)).doesNotThrowAnyException();
    }
}
