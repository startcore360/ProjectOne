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
class PayrollRunApprovalOutcomeHandlerTest {
    private static final UUID TENANT=UUID.randomUUID(), RUN=UUID.randomUUID(), INSTITUTION=UUID.randomUUID();
    private static final UUID APPROVAL=UUID.randomUUID(), CREATOR=UUID.randomUUID(), APPROVER=UUID.randomUUID();

    @Mock JdbcTemplate jdbc;
    @InjectMocks PayrollRunApprovalOutcomeHandler handler;

    @Test
    @DisplayName("A different approver appends the payroll decision and advances the run to APPROVED")
    void independentApproverCanApprove() throws Exception {
        stubRun();
        handler.apply(TENANT, approval(), true, APPROVER);
        verify(jdbc).update(anyString(), eq(TENANT), any(UUID.class), eq(INSTITUTION), eq(RUN),
                eq(APPROVAL), eq("APPROVED"), any(String.class), eq(APPROVER));
        verify(jdbc).update(anyString(), eq(APPROVER), eq(TENANT), eq(RUN));
    }

    @Test
    @DisplayName("The payroll run creator cannot approve the payroll run")
    void creatorCannotApproveOwnRun() throws Exception {
        stubRun();
        assertThrows(BusinessRuleViolationException.class, () -> handler.apply(TENANT, approval(), true, CREATOR));
        verify(jdbc, never()).update(anyString(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("A staff member cannot approve a payroll run containing their own pay")
    void paidStaffCannotApproveOwnLine() throws Exception {
        stubRun();
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(TENANT), eq(RUN), eq(APPROVER)))
                .thenReturn(1);

        assertThrows(BusinessRuleViolationException.class,
                () -> handler.apply(TENANT, approval(), true, APPROVER));

        verify(jdbc, never()).update(anyString(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    private void stubRun() throws Exception {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq(TENANT), eq(RUN)))
                .thenAnswer(invocation -> {
                    @SuppressWarnings("unchecked") ResultSetExtractor<Object> extractor=invocation.getArgument(1);
                    ResultSet rs=mock(ResultSet.class);
                    when(rs.next()).thenReturn(true);
                    when(rs.getObject("payroll_run_id",UUID.class)).thenReturn(RUN);
                    when(rs.getObject("institution_id",UUID.class)).thenReturn(INSTITUTION);
                    when(rs.getObject("created_by",UUID.class)).thenReturn(CREATOR);
                    when(rs.getObject("approval_request_id",UUID.class)).thenReturn(APPROVAL);
                    when(rs.getString("status")).thenReturn("SUBMITTED");
                    return extractor.extractData(rs);
                });
    }

    private ApprovalRequest approval() {
        return ApprovalRequest.builder().id(new ApprovalRequestId(TENANT,APPROVAL))
                .institutionId(INSTITUTION).processCode("PAYROLL_RUN_SCHOOL")
                .subjectType("PAYROLL_RUN").subjectId(RUN).requestedByUserId(CREATOR).build();
    }
}
