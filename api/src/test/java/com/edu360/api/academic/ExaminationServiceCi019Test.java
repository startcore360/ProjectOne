package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;

/** CI-019: two papers for the same class cannot clash in time on the same day. */
class ExaminationServiceCi019Test {

    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, UUID.randomUUID(), null, "Exam", false);

    private ExaminationService.ExamScheduleRequest request() {
        return new ExaminationService.ExamScheduleRequest(UUID.randomUUID(), UUID.randomUUID(),
                LocalDate.of(2026, 12, 20), LocalTime.of(10, 0), LocalTime.of(12, 0),
                new BigDecimal("100"), new BigDecimal("35"), null);
    }

    @Test
    @SuppressWarnings("unchecked")
    void refusesAnOverlappingPaperForTheSameClass() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);
        when(jdbc.query(contains("institution_id FROM app.exam_cycle"), any(ResultSetExtractor.class), any(Object[].class)))
                .thenReturn(institution);
        when(jdbc.queryForObject(contains("count(*)"), eq(Integer.class), any(Object[].class))).thenReturn(1);

        assertThatThrownBy(() -> new ExaminationService(jdbc, perms).schedule(tenant, actor, request()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("overlapping time");
    }
}
