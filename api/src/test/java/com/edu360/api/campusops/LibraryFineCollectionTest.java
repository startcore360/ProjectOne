package com.edu360.api.campusops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.test.util.ReflectionTestUtils;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;

/** A student fine on the fee account is collected on the fee screens only; every other fine as before. */
class LibraryFineCollectionTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final CampusOperationsService.FeeAccountExtraChargePort fees =
            mock(CampusOperationsService.FeeAccountExtraChargePort.class);
    private final CampusOperationsService service = new CampusOperationsService(jdbc, permissions, audit);
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), fine = UUID.randomUUID();
    private final TenantPrincipal librarian =
            new TenantPrincipal(tenant, UUID.randomUUID(), UserType.STAFF, "Librarian", false);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "feeAccountExtraChargePort", fees);
        when(permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.allow());
        open(fine);
        when(jdbc.update(contains("UPDATE app.library_fine"), eq(fine), eq(tenant), eq(institution))).thenReturn(1);
    }
    private void open(UUID id) {
        when(jdbc.query(contains("FOR UPDATE"), any(ResultSetExtractor.class), eq(fine), eq(tenant), eq(institution)))
                .thenReturn(id);
    }
    private void installment(String status) {
        when(fees.linkedInstallments(tenant, "LIBRARY_FINE", List.of(fine))).thenReturn(status == null ? Map.of()
                : Map.of(fine, new CampusOperationsService.LinkedInstallment(UUID.randomUUID(), status)));
    }

    @Test
    void unpaidOnTheFeeAccountIsRefusedAndNothingChanges() {
        installment("UNPAID");
        assertThatThrownBy(() -> service.payFine(tenant, librarian, institution, fine))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessage("This fine is on the student's fee account. Ask the Accountant or School Admin to collect it on the Collect fees page.");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void alreadyPaidOnTheFeeAccountClosesTheFineAndSaysNoMoneyWasTaken() {
        installment("PAID");
        assertThat(service.payFine(tenant, librarian, institution, fine)).containsEntry("status", "PAID");
        verify(jdbc).update(contains("amount_paid=amount-waived_amount"), eq(fine), eq(tenant), eq(institution));
        verify(audit).record(any(), any(), anyString(), eq(tenant.toString()), contains("No money was collected"));
    }

    @Test
    void aFineThatIsNotOnTheFeeAccountOrWhoseChargeWasCancelledIsCollectedAsBefore() {
        for (String status : new String[] {null, "CANCELLED"}) {
            org.mockito.Mockito.clearInvocations(jdbc);
            installment(status);
            assertThat(service.payFine(tenant, librarian, institution, fine)).containsEntry("status", "PAID");
            verify(jdbc).update(contains("SET amount_paid=amount,status='PAID'"), eq(fine), eq(tenant), eq(institution));
        }
    }

    @Test
    void aFineThatIsAlreadyPaidGivesTheSameErrorAsBefore() {
        open(null);
        assertThatThrownBy(() -> service.payFine(tenant, librarian, institution, fine))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessage("Fine not found or already paid.");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void theListSaysWhichFinesAreOnTheFeeAccount() {
        UUID staffFine = UUID.randomUUID();
        Map<String, Object> first = new HashMap<>(Map.of("id", fine)), second = new HashMap<>(Map.of("id", staffFine));
        when(jdbc.queryForList(contains("app.library_fine"), eq(tenant), eq(institution))).thenReturn(List.of(first, second));
        when(fees.linkedInstallments(tenant, "LIBRARY_FINE", List.of(fine, staffFine))).thenReturn(Map.of(fine,
                new CampusOperationsService.LinkedInstallment(UUID.randomUUID(), "UNPAID")));

        List<Map<String, Object>> fines = service.libraryFines(tenant, librarian, institution);

        assertThat(fines.get(0)).containsEntry("fee_installment_status", "UNPAID");
        assertThat(fines.get(1)).containsEntry("fee_installment_status", null);
    }
}
