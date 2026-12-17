package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** A period whose dates fall outside its school year is refused with the year's dates and what to pick. */
class TimetableSchoolYearDateTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final TimetableService service = new TimetableService(jdbc, mock(PermissionEvaluatorService.class));
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), session = UUID.randomUUID();

    @BeforeEach
    void year() {
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(Map.of(
                "session_label", "2027-28",
                "start_date", Date.valueOf("2027-01-01"),
                "end_date", Date.valueOf("2028-01-01")));
    }

    @Test
    void startBeforeTheYearIsRefusedInPlainWords() {
        assertThatThrownBy(() -> service.ensureInsideSchoolYear(tenant, institution, session,
                LocalDate.of(2026, 12, 8), null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Starts from date (08-12-2026) is outside the school year 2027-28")
                .hasMessageContaining("runs from 01-01-2027 to 01-01-2028")
                .hasMessageContaining("for example 01-01-2027");
    }

    @Test
    void endAfterTheYearIsRefused() {
        assertThatThrownBy(() -> service.ensureInsideSchoolYear(tenant, institution, session,
                LocalDate.of(2027, 2, 1), LocalDate.of(2028, 5, 1)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("end date (01-05-2028)");
    }

    @Test
    void datesInsideTheYearAreFine() {
        assertThatCode(() -> service.ensureInsideSchoolYear(tenant, institution, session,
                LocalDate.of(2027, 1, 1), null)).doesNotThrowAnyException();
    }
}
