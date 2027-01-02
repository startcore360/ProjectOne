package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.exception.BusinessRuleViolationException;

class StaffPayoutBankApprovalOutcomeHandlerTest {
    private final JdbcTemplate jdbc=mock(JdbcTemplate.class);
    private final StaffPayoutBankApprovalOutcomeHandler handler=new StaffPayoutBankApprovalOutcomeHandler(jdbc);

    @Test
    void supportsOnlyStaffBankChangeInboxRequests() {
        assertTrue(handler.supports(request("STAFF_BANK_ACCOUNT_CHANGE","STAFF_BANK_CHANGE")));
        assertFalse(handler.supports(request("STAFF_BANK_ACCOUNT_CHANGE","OTHER")));
        assertFalse(handler.supports(request("OTHER","STAFF_BANK_CHANGE")));
    }

    @Test
    void requesterCannotApproveTheirOwnBankAccountChange() throws Exception {
        UUID tenant=UUID.randomUUID(),actor=UUID.randomUUID(),revision=UUID.randomUUID(),institution=UUID.randomUUID();
        ApprovalRequest approval=request("STAFF_BANK_ACCOUNT_CHANGE","STAFF_BANK_CHANGE",revision,institution,actor);
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),eq(tenant),eq(revision)))
                .thenAnswer(invocation->{
                    @SuppressWarnings("unchecked") ResultSetExtractor<Object> extractor=invocation.getArgument(1);
                    ResultSet rs=mock(ResultSet.class);
                    when(rs.next()).thenReturn(true);
                    when(rs.getObject("staff_payout_bank_revision_id",UUID.class)).thenReturn(revision);
                    when(rs.getObject("institution_id",UUID.class)).thenReturn(institution);
                    when(rs.getObject("approval_request_id",UUID.class)).thenReturn(approval.getId().getApprovalRequestId());
                    when(rs.getObject("created_by",UUID.class)).thenReturn(actor);
                    return extractor.extractData(rs);
                });

        assertThrows(BusinessRuleViolationException.class,()->handler.apply(tenant,approval,true,actor));
        verify(jdbc,never()).update(anyString(),any(),any(),any(),any(),any(),any(),any());
    }

    @Test
    void rejectedChangeIsRecordedAsRejectedAndCannotBecomeEffective() throws Exception {
        UUID tenant=UUID.randomUUID(),requester=UUID.randomUUID(),reviewer=UUID.randomUUID();
        UUID revision=UUID.randomUUID(),institution=UUID.randomUUID();
        ApprovalRequest approval=request("STAFF_BANK_ACCOUNT_CHANGE","STAFF_BANK_CHANGE",revision,institution,requester);
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),eq(tenant),eq(revision)))
                .thenAnswer(invocation->{
                    @SuppressWarnings("unchecked") ResultSetExtractor<Object> extractor=invocation.getArgument(1);
                    ResultSet rs=mock(ResultSet.class);
                    when(rs.next()).thenReturn(true);
                    when(rs.getObject("staff_payout_bank_revision_id",UUID.class)).thenReturn(revision);
                    when(rs.getObject("institution_id",UUID.class)).thenReturn(institution);
                    when(rs.getObject("approval_request_id",UUID.class)).thenReturn(approval.getId().getApprovalRequestId());
                    when(rs.getObject("created_by",UUID.class)).thenReturn(requester);
                    return extractor.extractData(rs);
                });
        when(jdbc.queryForObject(anyString(),eq(Integer.class),eq(tenant),eq(revision))).thenReturn(0);

        handler.apply(tenant,approval,false,reviewer);

        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("INSERT INTO app.staff_payout_bank_decision"),
                org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.eq("REJECTED"),org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.any());
    }

    private static ApprovalRequest request(String subject,String process) {
        return request(subject,process,UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
    }
    private static ApprovalRequest request(String subject,String process,UUID revision,UUID institution,UUID actor) {
        return ApprovalRequest.builder()
                .id(new ApprovalRequestId(UUID.randomUUID(),UUID.randomUUID()))
                .institutionId(institution).processCode(process).subjectType(subject).subjectId(revision)
                .requestedByUserId(actor).requesterActiveRole("STAFF").status("PENDING")
                .createdBy(actor).updatedBy(actor).build();
    }
}
