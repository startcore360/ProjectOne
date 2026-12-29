package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** Both places that set an installment to PAID must tell the module that raised the charge. */
class InstallmentSettlementHookTest {
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final JdbcOperations plain = mock(JdbcOperations.class);
    private final InstallmentSettlementPort settlement = mock(InstallmentSettlementPort.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), account = UUID.randomUUID();
    private final UUID installment = UUID.randomUUID(), payment = UUID.randomUUID(), order = UUID.randomUUID();
    private String savedRequestKeyPayment;

    /** Answers each statement by its text, so the test does not depend on how many statements run. */
    @BeforeEach
    void answers() throws Exception {
        when(jdbc.getJdbcOperations()).thenReturn(plain);
        ResultSet row = mock(ResultSet.class);
        when(row.next()).thenReturn(true);
        when(row.getObject("student_installment_id", UUID.class)).thenReturn(installment);
        when(row.getObject(1, UUID.class)).thenReturn(installment);
        when(row.getObject("institution_id", UUID.class)).thenReturn(institution);
        when(row.getObject("student_fee_account_id", UUID.class)).thenReturn(account);
        when(row.getObject("academic_session_id", UUID.class)).thenReturn(UUID.randomUUID());
        when(row.getBigDecimal(anyString())).thenReturn(new BigDecimal("50.00"));
        when(row.getString("status")).thenReturn("UNPAID");
        when(row.getDate("due_date")).thenReturn(java.sql.Date.valueOf(LocalDate.of(2026, 12, 1)));
        when(jdbc.query(anyString(), any(MapSqlParameterSource.class), any(RowMapper.class))).thenAnswer(call ->
                new ArrayList<>(List.of(((RowMapper<?>) call.getArgument(2)).mapRow(row, 0))));
        when(jdbc.query(anyString(), any(MapSqlParameterSource.class), any(ResultSetExtractor.class))).thenAnswer(call -> {
            String sql = call.getArgument(0);
            MapSqlParameterSource args = call.getArgument(1);
            if (sql.contains("FROM app.gateway_order")) return Map.of("gatewayOrderId", order, "paymentId", payment,
                    "institutionId", institution, "orderAmount", new BigDecimal("50.00"));
            if (sql.contains("INTO app.payment_gateway_event")) return Boolean.TRUE;
            if (sql.contains("FROM app.payment WHERE") && sql.contains("FOR UPDATE")) return Map.of("status", "PENDING",
                    "accountId", account, "quotedAmount", new BigDecimal("50.00"));
            if (sql.contains("cheque_number")) return null;
            if (sql.contains("SELECT payment_id FROM app.payment")) return UUID.fromString(savedRequestKeyPayment);
            if (sql.contains("FROM app.student_fee_account")) return "ACTIVE";
            if (sql.contains("FROM app.student_installment")) return "UNPAID";
            if (sql.contains("FROM app.receipt_sequence")) return "R26/";
            return UUID.randomUUID();
        });
        when(jdbc.query(contains("user_type='SYSTEM'"), any(Map.class), any(ResultSetExtractor.class))).thenReturn(UUID.randomUUID());
        when(jdbc.queryForObject(anyString(), any(MapSqlParameterSource.class), eq(Boolean.class))).thenReturn(true);
        when(jdbc.queryForObject(anyString(), any(MapSqlParameterSource.class), eq(Integer.class))).thenReturn(1);
        when(jdbc.update(anyString(), any(MapSqlParameterSource.class))).thenAnswer(call -> {
            if (((String) call.getArgument(0)).contains("INSERT INTO app.payment\n")) {
                savedRequestKeyPayment = ((MapSqlParameterSource) call.getArgument(1)).getValue("paymentId").toString();
            }
            return 1;
        });
    }

    private PaymentReconciliationService.WebhookResult deliverWebhook() {
        PaymentWebhookSignatureVerifier verifier = mock(PaymentWebhookSignatureVerifier.class);
        PaymentGatewayCredentialsResolver credentials = mock(PaymentGatewayCredentialsResolver.class);
        when(credentials.resolve(tenant, institution)).thenReturn(
                new PaymentGatewayCredentialsResolver.PaymentGatewayCredentials(null, null, null, "key", "secret"));
        when(verifier.verifyStripe(any(), any(), any(), any())).thenReturn(true);
        byte[] raw = """
                {"id":"evt_1","type":"checkout.session.completed","data":{"object":{"id":"cs_1","payment_intent":"pi_1",
                 "payment_status":"paid","amount_total":5000,"currency":"inr",
                 "metadata":{"institution_id":"%s","payment_id":"%s"}}}}
                """.formatted(institution, payment).getBytes(StandardCharsets.UTF_8);
        return new PaymentReconciliationService(jdbc, new ObjectMapper(), verifier, credentials, settlement)
                .process(tenant, "STRIPE", raw, "signature", null);
    }

    @Test
    void offlinePaymentLocksTheSourceFirstAndReportsThePaidInstallment() {
        when(settlement.installmentsPaid(tenant, List.of(installment))).thenReturn(1);
        TenantPrincipal accountant = new TenantPrincipal(tenant, UUID.randomUUID(), UserType.STAFF, "Accountant", false);

        Map<String, Object> result = new OfflinePaymentService(jdbc, mock(PermissionEvaluatorService.class), audit, settlement)
                .record(tenant, accountant, new OfflinePaymentService.OfflinePaymentRequest(account, List.of(installment),
                        "CASH", new BigDecimal("50.00"), "request-key-1", null, null, null));

        assertThat(result).containsEntry("status", "PAID");
        var order = inOrder(settlement, jdbc);
        order.verify(settlement).lockSources(tenant, List.of(installment));
        order.verify(jdbc).query(contains("FOR UPDATE OF si"), any(MapSqlParameterSource.class), any(RowMapper.class));
        order.verify(jdbc).update(contains("SET status='PAID', settled_by='PAYMENT'"), any(MapSqlParameterSource.class));
        order.verify(settlement).installmentsPaid(tenant, List.of(installment));
        verify(audit).record(any(), any(), anyString(), eq(tenant.toString()), contains("1 library fine(s) marked paid"));
    }

    @Test
    void gatewayPaymentReportsThePaidInstallmentInsideASavepoint() {
        assertThat(deliverWebhook().outcome()).isEqualTo("APPLIED");
        var order = inOrder(settlement, jdbc, plain);
        order.verify(plain).execute("SAVEPOINT charge_source");
        order.verify(settlement).lockSources(tenant, List.of(installment));
        order.verify(plain).execute("RELEASE SAVEPOINT charge_source");
        order.verify(jdbc).update(contains("SET status='PAID', settled_by='PAYMENT'"), any(MapSqlParameterSource.class));
        order.verify(plain).execute("SAVEPOINT charge_source");
        order.verify(settlement).installmentsPaid(tenant, List.of(installment));
        order.verify(plain).execute("RELEASE SAVEPOINT charge_source");
    }

    @Test
    void aLibraryFailureNeverLosesAConfirmedGatewayPayment() {
        doThrow(new IllegalStateException("library is broken")).when(settlement).installmentsPaid(any(), any());
        assertThat(deliverWebhook().outcome()).isEqualTo("APPLIED");
        verify(plain).execute("ROLLBACK TO SAVEPOINT charge_source");
        verify(jdbc).update(contains("SET status='PAID', amount=:amount, confirmed_via='WEBHOOK'"), any(MapSqlParameterSource.class));
        verify(jdbc).update(contains("INSERT INTO app.receipt\n"), any(MapSqlParameterSource.class));
    }

    @Test
    void aRepeatedGatewayEventDoesNotTouchTheLibraryAgain() {
        when(jdbc.query(contains("INTO app.payment_gateway_event"), any(MapSqlParameterSource.class), any(ResultSetExtractor.class)))
                .thenReturn(Boolean.FALSE);
        assertThat(deliverWebhook().outcome()).isEqualTo("IGNORED_DUPLICATE");
        verifyNoInteractions(settlement);
    }
}
