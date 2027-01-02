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

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.test.util.ReflectionTestUtils;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.finance.FeeAssignmentService.LibraryFinePosting;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;

/** UD-43: fee setup never stops a book return, and a fine that stays with the library can still be waived. */
class LibraryFinePostingTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final CampusOperationsService.FeeAccountExtraChargePort fees =
            mock(CampusOperationsService.FeeAccountExtraChargePort.class);
    private final CampusOperationsService service = new CampusOperationsService(jdbc, permissions, audit);
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), loan = UUID.randomUUID();
    private final UUID student = UUID.randomUUID();
    private final Map<String, Object> loanRow = new HashMap<>();
    private final TenantPrincipal librarian =
            new TenantPrincipal(tenant, UUID.randomUUID(), UserType.STAFF, "Librarian", false);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "feeAccountExtraChargePort", fees);
        when(permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.allow());
        loanRow.put("book_id", UUID.randomUUID());
        loanRow.put("due_date", java.sql.Date.valueOf("2026-12-01"));
        loanRow.put("borrower_role", "STUDENT");
        loanRow.put("borrower_student_profile_id", student);
        when(jdbc.queryForList(contains("FROM app.book_circulation"), any(Object[].class))).thenReturn(List.of(loanRow));
        when(jdbc.update(contains("UPDATE app.library_catalog"), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(contains("fn_library_fine_amount"), eq(BigDecimal.class), any(Object[].class)))
                .thenReturn(new BigDecimal("50.00"));
    }

    private org.mockito.stubbing.OngoingStubbing<LibraryFinePosting> posting() {
        return when(fees.postLibraryFine(eq(tenant), eq(institution), eq(student), any(), any(), any()));
    }

    @Test
    void aSchoolWithALibraryFeeItemGetsTheFineOnTheFeeAccount() {
        posting().thenReturn(LibraryFinePosting.POSTED);
        assertThat(service.returnBook(tenant, librarian, institution, loan)).containsEntry("feePostingStatus", "POSTED");
    }

    @ParameterizedTest
    @CsvSource({"NO_FEE_ACCOUNT,no fee account yet", "ACCOUNT_CLOSED,fee account is closed",
            "NO_ASSIGNED_FEES,no approved fees are assigned", "NO_LIBRARY_HEAD,no fee item of the type Library",
            "PERIOD_LOCKED,accounts are locked"})
    void aMissingFeeSetupKeepsTheFineInTheLibrary(LibraryFinePosting outcome, String reason) {
        posting().thenReturn(outcome);
        Map<String, Object> result = service.returnBook(tenant, librarian, institution, loan);
        assertThat(result).containsEntry("status", "RETURNED").containsEntry("feePostingStatus", "KEPT_IN_LIBRARY");
        assertThat((String) result.get("message")).contains(reason).contains("Collect it here");
        verify(jdbc).update(contains("INSERT INTO app.library_fine("), any(Object[].class));
    }

    @Test
    void anOldLoanWithoutAStudentRecordIsStillReturned() {
        loanRow.put("borrower_student_profile_id", null);
        loanRow.put("borrower_user_id", UUID.randomUUID());
        assertThat(service.returnBook(tenant, librarian, institution, loan))
                .containsEntry("feePostingStatus", "KEPT_IN_LIBRARY");
        verify(fees, never()).postLibraryFine(any(), any(), any(), any(), any(), any());
    }

    @Test
    void aRealDatabaseErrorIsNotHidden() {
        posting().thenThrow(new DataAccessResourceFailureException("down"));
        assertThatThrownBy(() -> service.returnBook(tenant, librarian, institution, loan))
                .isInstanceOf(DataAccessResourceFailureException.class);
    }

    private void approveWaiver(boolean linked) {
        UUID waiver = UUID.randomUUID(), fine = UUID.randomUUID(), approver = UUID.randomUUID();
        when(jdbc.query(contains("FROM app.library_fine_waiver"), any(ResultSetExtractor.class), any(Object[].class)))
                .thenReturn(Map.of("institutionId", institution, "fineId", fine, "requestedBy", UUID.randomUUID(), "status", "PENDING"));
        when(jdbc.query(contains("FROM app.library_fine f"), any(ResultSetExtractor.class), any(Object[].class)))
                .thenReturn(Map.of("amount", new BigDecimal("50"), "paid", BigDecimal.ZERO, "waived", BigDecimal.ZERO, "borrowerRole", "STUDENT"));
        when(fees.linkedInstallments(tenant, "LIBRARY_FINE", List.of(fine))).thenReturn(linked
                ? Map.of(fine, new CampusOperationsService.LinkedInstallment(UUID.randomUUID(), "UNPAID")) : Map.of());
        when(fees.postReversalCredit(tenant, "LIBRARY_FINE", fine, waiver, approver)).thenReturn(true);
        ApprovalRequest request = ApprovalRequest.builder().id(new ApprovalRequestId(tenant, UUID.randomUUID()))
                .processCode("LIBRARY_FINE_WAIVER").subjectType("LIBRARY_FINE_WAIVER").subjectId(waiver).build();
        new LibraryFineWaiverApprovalOutcomeHandler(jdbc, audit, fees).apply(tenant, request, true, approver);
        verify(jdbc).update(contains("waived_amount=waived_amount+?"), any(Object[].class));
        verify(fees, org.mockito.Mockito.times(linked ? 1 : 0)).postReversalCredit(any(), any(), any(), any(), any());
    }

    @Test
    void aFineOnTheFeeAccountIsWaivedWithAFeeCredit() { approveWaiver(true); }

    @Test
    void aFineThatStayedInTheLibraryIsWaivedWithoutAFeeCredit() { approveWaiver(false); }
}
