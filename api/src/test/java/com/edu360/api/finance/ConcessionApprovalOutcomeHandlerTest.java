package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditLogService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** The order of the steps, and that nothing is written when an approval is refused. The amounts are in ScholarshipIT. */
class ConcessionApprovalOutcomeHandlerTest {
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final UUID tenant = UUID.randomUUID(), concession = UUID.randomUUID(), installment = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final AuditLogService audit = mock(AuditLogService.class);
    private final List<String> steps = new ArrayList<>();
    private List<UUID> openPayments = List.of();
    private boolean locked;
    private String status = "UNPAID";

    private final FeeCredits credits = new FeeCredits(jdbc, mock(InstallmentSettlementPort.class)) {
        @Override
        void lock(UUID tenantId, List<UUID> ids) { steps.add("lock"); }

        @Override
        void settleWhenNothingLeft(UUID tenantId, java.util.Collection<UUID> ids, UUID actor) { steps.add("settle"); }
    };

    @BeforeEach
    void answers() {
        when(jdbc.query(anyString(), any(MapSqlParameterSource.class), any(ResultSetExtractor.class))).thenAnswer(call -> {
            if (call.getArgument(0, String.class).contains("FROM app.concession")) {
                return Map.of("institutionId", institution, "accountId", tenant, "installmentId", installment, "feeHeadId", tenant,
                        "amount", new BigDecimal("50"), "status", "REQUESTED");
            }
            steps.add("read");
            return Map.of("institutionId", tenant, "status", status, "academicSessionId", tenant, "netDue", new BigDecimal("50"));
        });
        when(jdbc.queryForList(anyString(), any(Map.class), any(Class.class))).thenAnswer(call -> openPayments);
        when(jdbc.queryForObject(anyString(), any(MapSqlParameterSource.class), any(Class.class))).thenAnswer(call -> locked);
        when(jdbc.update(anyString(), any(MapSqlParameterSource.class))).thenAnswer(call -> {
            String sql = call.getArgument(0, String.class);
            steps.add(sql.contains("ledger_entry") ? "post" : sql.contains("APPLIED") ? "applied" : "rejected");
            return 1;
        });
    }

    private void decide(boolean approved) {
        new ConcessionApprovalOutcomeHandler(jdbc, audit, credits).apply(tenant,
                ApprovalRequest.builder().id(new ApprovalRequestId(tenant, UUID.randomUUID())).subjectId(concession).build(),
                approved, UUID.randomUUID());
    }

    @Test
    void theInstalmentIsLockedBeforeTheAmountIsRead() {
        decide(true);
        assertThat(steps).containsExactly("lock", "read", "post", "applied", "settle");
        assertAudit("APPLIED");
    }

    @Test
    void aRejectionNeedsNoInstalmentAndNoOpenMonth() {
        locked = true;
        openPayments = List.of(installment);
        decide(false);
        assertThat(steps).containsExactly("rejected");
        assertAudit("REJECTED");
    }

    @Test
    void aRefusedApprovalWritesNothing() {
        locked = true;
        assertRefused("CONCESSION_PERIOD_LOCKED");
        openPayments = List.of(installment);
        assertRefused("CONCESSION_ONLINE_PAYMENT_OPEN");
        status = "PAID";
        assertRefused("CONCESSION_INSTALLMENT_NOT_OPEN");
    }

    private void assertAudit(String status) {
        ArgumentCaptor<AuditEntry> entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(entry.capture());
        assertThat(entry.getValue().actionCode()).isEqualTo("CONCESSION_APPROVE");
        assertThat(entry.getValue().institutionId()).isEqualTo(institution);
        assertThat(entry.getValue().entityId()).isEqualTo(concession);
        assertThat(entry.getValue().newValues()).containsEntry("status", status);
    }

    private void assertRefused(String code) {
        steps.clear();
        assertThatThrownBy(() -> decide(true)).hasFieldOrPropertyWithValue("errorCode", code);
        assertThat(steps).containsExactly("lock", "read");
        verifyNoInteractions(audit);
    }
}
