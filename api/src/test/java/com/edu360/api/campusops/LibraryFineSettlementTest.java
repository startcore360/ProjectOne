package com.edu360.api.campusops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.annotation.Transactional;

class LibraryFineSettlementTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final CampusOperationsService.FeeAccountExtraChargePort fees =
            mock(CampusOperationsService.FeeAccountExtraChargePort.class);
    private final LibraryFineSettlement settlement = new LibraryFineSettlement(jdbc, fees);
    private final UUID tenant = UUID.randomUUID(), installment = UUID.randomUUID();

    private void openFines(UUID... fines) {
        when(jdbc.query(contains("f.status='OUTSTANDING'"), any(RowMapper.class), eq(tenant), eq(installment)))
                .thenReturn(List.of(fines));
    }
    private void linked(Map<UUID, UUID> installmentByFine) {
        Map<UUID, CampusOperationsService.LinkedInstallment> links = new java.util.HashMap<>();
        installmentByFine.forEach((fine, id) ->
                links.put(fine, new CampusOperationsService.LinkedInstallment(id, "PAID")));
        when(fees.linkedInstallments(eq(tenant), eq("LIBRARY_FINE"), any())).thenReturn(links);
    }

    @Test
    void closesOnlyTheFineWhoseOwnInstallmentWasPaid() {
        UUID paid = UUID.randomUUID(), otherInstallment = UUID.randomUUID(), notOnFeeAccount = UUID.randomUUID();
        openFines(paid, otherInstallment, notOnFeeAccount);
        linked(Map.of(paid, installment, otherInstallment, UUID.randomUUID()));
        when(jdbc.update(anyString(), eq(tenant), eq(paid))).thenReturn(1);

        assertThat(settlement.installmentsPaid(tenant, List.of(installment))).isEqualTo(1);

        // A waived part is not money received, and a closed fine is never written again.
        verify(jdbc).update(contains("amount_paid=amount-waived_amount"), eq(tenant), eq(paid));
        verify(jdbc).update(contains("AND status='OUTSTANDING'"), eq(tenant), eq(paid));
        verify(jdbc, never()).update(anyString(), eq(tenant), eq(otherInstallment));
        verify(jdbc, never()).update(anyString(), eq(tenant), eq(notOnFeeAccount));
    }

    @Test
    void aPaymentWithoutOpenFinesWritesNothing() {
        openFines();
        assertThat(settlement.installmentsPaid(tenant, List.of(installment))).isZero();
        settlement.lockSources(tenant, List.of(installment));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
        verify(fees, never()).linkedInstallments(any(), anyString(), any());
    }

    @Test
    void locksFinesInOneFixedOrder() {
        List<UUID> sorted = Stream.of(UUID.randomUUID(), UUID.randomUUID()).sorted().toList();
        openFines(sorted.get(1), sorted.get(0));
        linked(Map.of(sorted.get(0), installment, sorted.get(1), installment));

        settlement.lockSources(tenant, List.of(installment));

        var order = inOrder(jdbc);
        order.verify(jdbc).query(contains("FOR UPDATE"), any(ResultSetExtractor.class), eq(tenant), eq(sorted.get(0)));
        order.verify(jdbc).query(contains("FOR UPDATE"), any(ResultSetExtractor.class), eq(tenant), eq(sorted.get(1)));
    }

    @Test
    void isNotTransactionalSoAFailureCannotRollBackAGatewayPayment() {
        assertThat(AnnotatedElementUtils.hasAnnotation(LibraryFineSettlement.class, Transactional.class)).isFalse();
        for (var method : LibraryFineSettlement.class.getDeclaredMethods()) {
            assertThat(AnnotatedElementUtils.hasAnnotation(method, Transactional.class)).isFalse();
        }
    }
}
