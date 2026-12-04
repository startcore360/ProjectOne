package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;

class FeeAssignmentServiceExtraChargeTest {
    // Map.of allows only 10 pairs; the source ledger row has 11 fields.
    private static Map<String,Object> m(Object... kv){ Map<String,Object> r=new java.util.LinkedHashMap<>(); for(int i=0;i<kv.length;i+=2) r.put((String)kv[i],kv[i+1]); return r; }

    @Test
    void transportStopReversalUsesSameIdempotentC8LedgerPath() {
        NamedParameterJdbcTemplate jdbc=mock(NamedParameterJdbcTemplate.class);
        JdbcTemplate raw=mock(JdbcTemplate.class);
        when(jdbc.getJdbcTemplate()).thenReturn(raw);
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),allocation=UUID.randomUUID();
        UUID actor=UUID.randomUUID(),sourceLedger=UUID.randomUUID();
        Map<String,Object> sourceRow=m(
                "ledgerId",sourceLedger,"institutionId",institution,"accountId",UUID.randomUUID(),
                "sessionId",UUID.randomUUID(),"amount",new BigDecimal("125.00"),"currency","INR",
                "feeHeadId",UUID.randomUUID(),"installmentId",UUID.randomUUID(),"direction","DEBIT","installmentStatus","UNPAID","paidAmount",new BigDecimal("0.00"));
        UUID reversalLedgerId=UUID.nameUUIDFromBytes(("EDU360_C8_REVERSAL_V1:"+tenant+":TRANSPORT_STOP:"+allocation+":"+allocation).getBytes(StandardCharsets.UTF_8));
        Map<String,Object> sourceRowCancelled=new java.util.HashMap<>(sourceRow);
        sourceRowCancelled.put("installmentStatus","CANCELLED");
        Map<String,Object> priorRow=Map.of("ledgerId",reversalLedgerId);
        when(raw.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(false);
        when(jdbc.update(anyString(),any(MapSqlParameterSource.class))).thenReturn(1);
        org.mockito.Mockito.doReturn(sourceRow).doReturn(null).doReturn(sourceRowCancelled).doReturn(priorRow)
                .when(jdbc).query(anyString(),any(MapSqlParameterSource.class),any(ResultSetExtractor.class));
        FeeAssignmentService service=new FeeAssignmentService(jdbc,
                mock(PermissionEvaluatorService.class),mock(AuditLogService.class));

        assertThat(service.postReversalCredit(tenant,"TRANSPORT_STOP",allocation,allocation,actor)).isTrue();
        assertThat(service.postReversalCredit(tenant,"TRANSPORT_STOP",allocation,allocation,actor)).isTrue();

        verify(jdbc,times(2)).update(anyString(),any(MapSqlParameterSource.class));
        verify(raw,times(2)).execute(anyString());
    }

    @Test
    void paidTransportChargeIsNotReversedWithoutFinanceCreditPolicy() {
        NamedParameterJdbcTemplate jdbc=mock(NamedParameterJdbcTemplate.class);
        JdbcTemplate raw=mock(JdbcTemplate.class);
        when(jdbc.getJdbcTemplate()).thenReturn(raw);
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),allocation=UUID.randomUUID();
        UUID actor=UUID.randomUUID(),sourceLedger=UUID.randomUUID();
        Map<String,Object> sourceRow=m(
                "ledgerId",sourceLedger,"institutionId",institution,"accountId",UUID.randomUUID(),
                "sessionId",UUID.randomUUID(),"amount",new BigDecimal("125.00"),"currency","INR",
                "feeHeadId",UUID.randomUUID(),"installmentId",UUID.randomUUID(),"direction","DEBIT",
                "installmentStatus","PAID","paidAmount",new BigDecimal("125.00"));
        org.mockito.Mockito.doReturn(sourceRow).doReturn(null).when(jdbc)
                .query(anyString(),any(MapSqlParameterSource.class),any(ResultSetExtractor.class));
        FeeAssignmentService service=new FeeAssignmentService(jdbc,
                mock(PermissionEvaluatorService.class),mock(AuditLogService.class));

        assertThatThrownBy(()->service.postReversalCredit(tenant,"TRANSPORT_STOP",allocation,allocation,actor))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("linked installment is paid");
        verify(jdbc,never()).update(anyString(),any(MapSqlParameterSource.class));
    }

    @Test
    void partiallyPaidTransportChargeIsNotReversed() {
        NamedParameterJdbcTemplate jdbc=mock(NamedParameterJdbcTemplate.class);
        JdbcTemplate raw=mock(JdbcTemplate.class);
        when(jdbc.getJdbcTemplate()).thenReturn(raw);
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),allocation=UUID.randomUUID();
        UUID actor=UUID.randomUUID(),sourceLedger=UUID.randomUUID();
        Map<String,Object> sourceRow=m(
                "ledgerId",sourceLedger,"institutionId",institution,"accountId",UUID.randomUUID(),
                "sessionId",UUID.randomUUID(),"amount",new BigDecimal("125.00"),"currency","INR",
                "feeHeadId",UUID.randomUUID(),"installmentId",UUID.randomUUID(),"direction","DEBIT",
                "installmentStatus","UNPAID","paidAmount",new BigDecimal("25.00"));
        org.mockito.Mockito.doReturn(sourceRow).doReturn(null).when(jdbc)
                .query(anyString(),any(MapSqlParameterSource.class),any(ResultSetExtractor.class));
        FeeAssignmentService service=new FeeAssignmentService(jdbc,
                mock(PermissionEvaluatorService.class),mock(AuditLogService.class));

        assertThatThrownBy(()->service.postReversalCredit(tenant,"TRANSPORT_STOP",allocation,allocation,actor))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("partially paid");
        verify(jdbc,never()).update(anyString(),any(MapSqlParameterSource.class));
    }

    @Test
    void lockedAccountingPeriodBlocksTransportReversal() {
        NamedParameterJdbcTemplate jdbc=mock(NamedParameterJdbcTemplate.class);
        JdbcTemplate raw=mock(JdbcTemplate.class);
        when(jdbc.getJdbcTemplate()).thenReturn(raw);
        when(raw.queryForObject(anyString(),eq(Boolean.class),any(Object[].class))).thenReturn(true);
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),allocation=UUID.randomUUID();
        UUID actor=UUID.randomUUID(),sourceLedger=UUID.randomUUID();
        Map<String,Object> sourceRow=m(
                "ledgerId",sourceLedger,"institutionId",institution,"accountId",UUID.randomUUID(),
                "sessionId",UUID.randomUUID(),"amount",new BigDecimal("125.00"),"currency","INR",
                "feeHeadId",UUID.randomUUID(),"installmentId",UUID.randomUUID(),"direction","DEBIT",
                "installmentStatus","UNPAID","paidAmount",new BigDecimal("0.00"));
        org.mockito.Mockito.doReturn(sourceRow).doReturn(null).when(jdbc)
                .query(anyString(),any(MapSqlParameterSource.class),any(ResultSetExtractor.class));
        FeeAssignmentService service=new FeeAssignmentService(jdbc,
                mock(PermissionEvaluatorService.class),mock(AuditLogService.class));

        assertThatThrownBy(()->service.postReversalCredit(tenant,"TRANSPORT_STOP",allocation,allocation,actor))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("accounting period is locked");
        verify(jdbc,never()).update(anyString(),any(MapSqlParameterSource.class));
    }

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
