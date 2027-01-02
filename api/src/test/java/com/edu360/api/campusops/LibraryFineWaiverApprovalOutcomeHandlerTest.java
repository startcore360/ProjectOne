package com.edu360.api.campusops;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class LibraryFineWaiverApprovalOutcomeHandlerTest {
    @Test
    void waiverApprovalUsesExistingPoT04ConcessionAction() {
        ApprovalRequest request=request(UUID.randomUUID(),UUID.randomUUID());
        org.assertj.core.api.Assertions.assertThat(ApprovalInboxService.resolveApprovalAction(request))
                .isEqualTo("CONCESSION_APPROVE");
    }

    @Test
    void approvalWaivesRemainingBalanceAndRecordsDecision() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        when(jdbc.update(anyString(),any(Object[].class))).thenReturn(1);
        AuditLogService audit=mock(AuditLogService.class);
        CampusOperationsService.FeeAccountExtraChargePort fees=mock(CampusOperationsService.FeeAccountExtraChargePort.class);
        when(fees.postReversalCredit(any(),eq("LIBRARY_FINE"),any(),any(),any())).thenReturn(true);
        LibraryFineWaiverApprovalOutcomeHandler handler=new LibraryFineWaiverApprovalOutcomeHandler(jdbc,audit,fees);
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),waiver=UUID.randomUUID();
        UUID fine=UUID.randomUUID(),requester=UUID.randomUUID(),approver=UUID.randomUUID(),approvalId=UUID.randomUUID();
        when(fees.linkedInstallments(tenant,"LIBRARY_FINE",java.util.List.of(fine))).thenReturn(
                Map.of(fine,new CampusOperationsService.LinkedInstallment(UUID.randomUUID(),"UNPAID")));
        ApprovalRequest request=request(waiver,approvalId);
        doAnswer(invocation -> {
            String sql=invocation.getArgument(0);
            if(sql.contains("approval_step")) return "Approved with supporting evidence.";
            if(sql.contains("FROM app.library_fine_waiver")) return Map.of("institutionId",institution,"fineId",fine,"requestedBy",requester,"status","PENDING");
            if(sql.contains("FROM app.library_fine f")) {
                org.assertj.core.api.Assertions.assertThat(sql).contains("borrower_role");
                return Map.of("amount",new BigDecimal("100.00"),
                    "paid",new BigDecimal("0.00"),"waived",new BigDecimal("0.00"),"borrowerRole","STUDENT");
            }
            return Map.of("institutionId",institution,"fineId",fine,"requestedBy",requester,"status","PENDING");
        }).when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));

        handler.apply(tenant,request,true,approver);

        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("SET waived_amount=waived_amount+?"),
                eq(new BigDecimal("100.00")),eq(fine),eq(tenant),eq(institution));
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("SET status=?,decided_by_user_id=?"),
                any(),any(),org.mockito.ArgumentMatchers.<Object>argThat(a->a instanceof String s&&s.contains("C8 reversal credit was posted")),any(),any(),any());
        verify(fees).postReversalCredit(eq(tenant),eq("LIBRARY_FINE"),eq(fine),eq(waiver),eq(approver));
        verify(audit).record(eq(com.edu360.api.audit.AuditEventType.APPROVAL),
                org.mockito.ArgumentMatchers.isNull(),eq(approver.toString()),eq(tenant.toString()),
                contains("C8 reversal credit was posted"));
    }

    @Test
    void waiverWithAnAppliedPaymentIsBlockedUntilFinanceDefinesCreditTreatment() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        AuditLogService audit=mock(AuditLogService.class);
        CampusOperationsService.FeeAccountExtraChargePort fees=mock(CampusOperationsService.FeeAccountExtraChargePort.class);
        LibraryFineWaiverApprovalOutcomeHandler handler=new LibraryFineWaiverApprovalOutcomeHandler(jdbc,audit,fees);
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),waiver=UUID.randomUUID();
        UUID fine=UUID.randomUUID(),requester=UUID.randomUUID(),approver=UUID.randomUUID();
        ApprovalRequest request=request(waiver,UUID.randomUUID());
        doAnswer(invocation -> {
            String sql=invocation.getArgument(0);
            if(sql.contains("FROM app.library_fine_waiver")) return Map.of("institutionId",institution,"fineId",fine,"requestedBy",requester,"status","PENDING");
            if(sql.contains("FROM app.library_fine f")) return Map.of("amount",new BigDecimal("100.00"),
                    "paid",new BigDecimal("20.00"),"waived",new BigDecimal("10.00"),"borrowerRole","STUDENT");
            return "Approved with supporting evidence.";
        }).when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));

        assertThatThrownBy(()->handler.apply(tenant,request,true,approver))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("payment has already been applied");
        verify(fees,org.mockito.Mockito.never()).postReversalCredit(any(),anyString(),any(),any(),any());
        verify(jdbc,org.mockito.Mockito.never()).update(anyString(),any(Object[].class));
    }

    @Test
    void requesterCannotApproveOrRejectTheirOwnWaiver() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        LibraryFineWaiverApprovalOutcomeHandler handler=new LibraryFineWaiverApprovalOutcomeHandler(
                jdbc,mock(AuditLogService.class),mock(CampusOperationsService.FeeAccountExtraChargePort.class));
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),waiver=UUID.randomUUID();
        UUID requester=UUID.randomUUID();
        ApprovalRequest request=request(waiver,UUID.randomUUID());
        doAnswer(invocation -> Map.of("institutionId",institution,"fineId",UUID.randomUUID(),
                "requestedBy",requester,"status","PENDING"))
                .when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));

        assertThatThrownBy(()->handler.apply(tenant,request,true,requester))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("cannot approve their own");
        org.mockito.Mockito.verify(jdbc,org.mockito.Mockito.never()).update(anyString(),any(Object[].class));
    }

    private static ApprovalRequest request(UUID waiver,UUID approvalId) {
        ApprovalRequest request=mock(ApprovalRequest.class);
        ApprovalRequestId id=mock(ApprovalRequestId.class);
        when(id.getApprovalRequestId()).thenReturn(approvalId);
        when(request.getId()).thenReturn(id);
        when(request.getSubjectId()).thenReturn(waiver);
        when(request.getProcessCode()).thenReturn("LIBRARY_FINE_WAIVER");
        when(request.getSubjectType()).thenReturn("LIBRARY_FINE_WAIVER");
        return request;
    }
}
