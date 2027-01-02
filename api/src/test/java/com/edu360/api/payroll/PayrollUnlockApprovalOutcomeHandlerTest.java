package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.exception.BusinessRuleViolationException;

@ExtendWith(MockitoExtension.class)
class PayrollUnlockApprovalOutcomeHandlerTest {
    private static final UUID TENANT=UUID.randomUUID(), UNLOCK=UUID.randomUUID(), RUN=UUID.randomUUID();
    private static final UUID INSTITUTION=UUID.randomUUID(), APPROVAL=UUID.randomUUID();
    private static final UUID REQUESTER=UUID.randomUUID(), APPROVER=UUID.randomUUID();

    @Mock JdbcTemplate jdbc;
    @InjectMocks PayrollUnlockApprovalOutcomeHandler handler;

    @Test
    @DisplayName("An approved unlock returns the month to DRAFT and consumes the approval once")
    void approvedUnlockReturnsRunToDraft() throws Exception {
        stubUnlock("PENDING");
        handler.apply(TENANT, approval(), true, APPROVER);
        verify(jdbc).update(anyString(), eq("APPROVED"), eq(APPROVER), any(String.class), eq(TENANT), eq(UNLOCK));
        verify(jdbc).update(anyString(), eq(TENANT), eq(RUN));
    }

    @Test
    @DisplayName("A used unlock request cannot be approved a second time")
    void usedUnlockCannotBeReused() throws Exception {
        stubUnlock("USED");
        assertThrows(BusinessRuleViolationException.class, () -> handler.apply(TENANT, approval(), true, APPROVER));
        verify(jdbc, never()).update(anyString(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("The person who requested an unlock cannot approve it")
    void requesterCannotApproveUnlock() throws Exception {
        stubUnlock("PENDING");
        assertThrows(BusinessRuleViolationException.class, () -> handler.apply(TENANT, approval(), true, REQUESTER));
        verify(jdbc, never()).update(anyString(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("A staff payee cannot approve an unlock for a month that includes their own pay")
    void payeeCannotApproveOwnUnlock() throws Exception {
        stubUnlock("PENDING");
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(TENANT), eq(RUN), eq(APPROVER)))
                .thenReturn(1);
        assertThrows(BusinessRuleViolationException.class,
                () -> handler.apply(TENANT, approval(), true, APPROVER));
        verify(jdbc, never()).update(anyString(), any(), any(), any(), any(), any());
    }

    private void stubUnlock(String status) throws Exception {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq(TENANT), eq(UNLOCK)))
                .thenAnswer(invocation -> {
                    @SuppressWarnings("unchecked") ResultSetExtractor<Object> extractor=invocation.getArgument(1);
                    ResultSet rs=mock(ResultSet.class);
                    when(rs.next()).thenReturn(true);
                    when(rs.getObject("payroll_unlock_request_id",UUID.class)).thenReturn(UNLOCK);
                    when(rs.getObject("payroll_run_id",UUID.class)).thenReturn(RUN);
                    when(rs.getObject("institution_id",UUID.class)).thenReturn(INSTITUTION);
                    when(rs.getObject("requested_by",UUID.class)).thenReturn(REQUESTER);
                    when(rs.getObject("approval_request_id",UUID.class)).thenReturn(APPROVAL);
                    when(rs.getString("status")).thenReturn(status);
                    return extractor.extractData(rs);
                });
    }

    private ApprovalRequest approval() {
        return ApprovalRequest.builder().id(new ApprovalRequestId(TENANT,APPROVAL))
                .institutionId(INSTITUTION).processCode("PAYROLL_UNLOCK_SCHOOL")
                .subjectType("PAYROLL_UNLOCK_REQUEST").subjectId(UNLOCK)
                .requestedByUserId(REQUESTER).build();
    }
}
