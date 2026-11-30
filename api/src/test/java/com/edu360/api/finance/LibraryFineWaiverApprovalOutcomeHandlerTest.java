package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.approval.ApprovalRequest;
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
    void approvalWaivesOnlyOutstandingBalanceAndAuditsConcessionAuthority() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        AuditLogService audit=mock(AuditLogService.class);
        LibraryFineWaiverApprovalOutcomeHandler handler=new LibraryFineWaiverApprovalOutcomeHandler(jdbc,audit);
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),waiverId=UUID.randomUUID();
        UUID fineId=UUID.randomUUID(),requester=UUID.randomUUID(),approver=UUID.randomUUID(),approvalId=UUID.randomUUID();
        ApprovalRequest request=mock(ApprovalRequest.class);
        when(request.getProcessCode()).thenReturn("LIBRARY_FINE_WAIVER");
        when(request.getSubjectType()).thenReturn("LIBRARY_FINE_WAIVER");
        when(request.getSubjectId()).thenReturn(waiverId);
        org.mockito.Mockito.when(jdbc.query(anyString(),any(ResultSetExtractor.class),any(Object[].class)))
                .thenAnswer(invocation -> {
                    String sql=invocation.getArgument(0);
                    if(sql.contains("approval_step")) return "Approved with supporting evidence.";
                    if(sql.contains("library_fine")) return Map.of("amount",new BigDecimal("100.00"),
                            "amountPaid",new BigDecimal("20.00"),"waivedAmount",new BigDecimal("10.00"),
                            "status","OUTSTANDING");
                    return Map.of("id",waiverId,"institutionId",institution,"fineId",fineId,
                            "requestedBy",requester,"status","PENDING","approvalRequestId",approvalId);
                });

        handler.apply(tenant,request,true,approver);

        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("SET waived_amount=waived_amount+?"),
                org.mockito.ArgumentMatchers.argThat(args -> args.length==5
                        && new BigDecimal("70.00").equals(args[0])));
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("SET status=?,decided_by_user_id=?"),
                any(Object[].class));
        verify(audit).record(any(com.edu360.api.audit.AuditEntry.class));
    }

    @Test
    void requesterCannotApproveTheirOwnWaiver() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        LibraryFineWaiverApprovalOutcomeHandler handler=new LibraryFineWaiverApprovalOutcomeHandler(
                jdbc,mock(AuditLogService.class));
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),waiverId=UUID.randomUUID();
        UUID requester=UUID.randomUUID();
        ApprovalRequest request=mock(ApprovalRequest.class);
        when(request.getProcessCode()).thenReturn("LIBRARY_FINE_WAIVER");
        when(request.getSubjectType()).thenReturn("LIBRARY_FINE_WAIVER");
        when(request.getSubjectId()).thenReturn(waiverId);
        doReturn(Map.of("id",waiverId,"institutionId",institution,"fineId",UUID.randomUUID(),
                "requestedBy",requester,"status","PENDING","approvalRequestId",UUID.randomUUID()))
                .when(jdbc).query(anyString(),any(ResultSetExtractor.class),any(Object[].class));

        assertThatThrownBy(()->handler.apply(tenant,request,true,requester))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("cannot approve or reject");
        org.mockito.Mockito.verify(jdbc,org.mockito.Mockito.never()).update(anyString(),any(Object[].class));
    }
}
