package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.rbac.PermissionEvaluatorService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

class FeeAssignmentServiceReversalTest {
    // Map.of allows only 10 pairs; the source ledger row has 11 fields.
    private static Map<String,Object> m(Object... kv){ Map<String,Object> r=new java.util.LinkedHashMap<>(); for(int i=0;i<kv.length;i+=2) r.put((String)kv[i],kv[i+1]); return r; }

    @Test
    void repeatedSourceReversalPostsOnlyOneLedgerEntry() {
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        JdbcTemplate underlying = mock(JdbcTemplate.class);
        when(jdbc.getJdbcTemplate()).thenReturn(underlying);
        doNothing().when(underlying).execute(anyString());
        when(underlying.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(false);

        UUID tenant = UUID.randomUUID();
        UUID sourceLedger = UUID.randomUUID();
        UUID institution = UUID.randomUUID();
        UUID account = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        UUID feeHead = UUID.randomUUID();
        UUID installment = UUID.randomUUID();
        UUID source = UUID.randomUUID();
        UUID reference = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        UUID reversalLedgerId = UUID.nameUUIDFromBytes(("EDU360_C8_REVERSAL_V1:" + tenant + ":LIBRARY_FINE:" + source + ":" + reference).getBytes(StandardCharsets.UTF_8));
        AtomicInteger priorChecks = new AtomicInteger();
        AtomicInteger sourceChecks = new AtomicInteger();

        when(jdbc.query(anyString(), any(MapSqlParameterSource.class), any(ResultSetExtractor.class)))
                .thenAnswer(invocation -> {
                    String sql = invocation.getArgument(0);
                    if (sql.contains("SELECT le.ledger_entry_id")) {
                        String status = sourceChecks.incrementAndGet() == 1 ? "UNPAID" : "CANCELLED";
                        return m("ledgerId", sourceLedger, "institutionId", institution,
                                "accountId", account, "sessionId", session,
                                "amount", new BigDecimal("25.00"), "currency", "INR",
                                "feeHeadId", feeHead, "installmentId", installment, "direction", "DEBIT",
                                "installmentStatus", status, "paidAmount", new BigDecimal("0.00"));
                    }
                    if (sql.contains("entry_type='REVERSAL' AND reverses_entry_id")) {
                        return priorChecks.incrementAndGet() == 1 ? null : Map.of("ledgerId", reversalLedgerId);
                    }
                    throw new AssertionError("Unexpected C8 reversal query");
                });
        when(jdbc.update(anyString(), any(MapSqlParameterSource.class))).thenReturn(1);

        FeeAssignmentService service = new FeeAssignmentService(jdbc,
                mock(PermissionEvaluatorService.class), mock(AuditLogService.class));

        assertThat(service.postReversalCredit(tenant, "LIBRARY_FINE", source, reference, actor)).isTrue();
        assertThat(service.postReversalCredit(tenant, "LIBRARY_FINE", source, reference, actor)).isTrue();

        ArgumentCaptor<MapSqlParameterSource> updates = ArgumentCaptor.forClass(MapSqlParameterSource.class);
        verify(jdbc, times(2)).update(anyString(), updates.capture());
        assertThat(updates.getAllValues().get(0).getValue("ledgerId")).isEqualTo(reversalLedgerId);
        assertThat(updates.getAllValues().get(0).getValue("narrative")).isEqualTo("Library fine waiver reversal");
    }
}
