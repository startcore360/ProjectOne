package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.rbac.PermissionEvaluatorService;

class FeeAssignmentServiceExtraChargeTest {
    @Test
    void existingSourceReferenceMakesEveryRepeatANoOp() {
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        JdbcTemplate raw = mock(JdbcTemplate.class);
        when(jdbc.getJdbcTemplate()).thenReturn(raw);
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID();
        UUID student = UUID.randomUUID(), source = UUID.randomUUID(), actor = UUID.randomUUID();
        UUID installment = UUID.randomUUID();
        doReturn(installment).when(jdbc).query(anyString(), any(MapSqlParameterSource.class),
                any(ResultSetExtractor.class));
        FeeAssignmentService service = new FeeAssignmentService(jdbc,
                mock(PermissionEvaluatorService.class), mock(AuditLogService.class));

        UUID first = service.postExtraCharge(tenant, institution, student, new BigDecimal("125.00"),
                "LIBRARY", "LIBRARY_FINE", source, actor);
        UUID second = service.postExtraCharge(tenant, institution, student, new BigDecimal("125.00"),
                "LIBRARY", "LIBRARY_FINE", source, actor);

        assertThat(first).isEqualTo(installment);
        assertThat(second).isEqualTo(installment);
        verify(raw, times(2)).execute(anyString());
        verify(jdbc, never()).update(anyString(), any(MapSqlParameterSource.class));
    }
}
