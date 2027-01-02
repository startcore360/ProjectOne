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
class SalaryAssignmentApprovalOutcomeHandlerTest {
    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID REVISION = UUID.randomUUID();
    private static final UUID INSTITUTION = UUID.randomUUID();
    private static final UUID APPROVAL = UUID.randomUUID();
    private static final UUID REQUESTER = UUID.randomUUID();
    private static final UUID APPROVER = UUID.randomUUID();

    @Mock JdbcTemplate jdbc;
    @InjectMocks SalaryAssignmentApprovalOutcomeHandler handler;

    @Test
    @DisplayName("An approved inbox decision appends the effective salary revision decision")
    void approvedDecisionIsAppended() throws Exception {
        stubRevision();
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(TENANT), eq(REVISION))).thenReturn(0);

        handler.apply(TENANT, approval(), true, APPROVER);

        verify(jdbc).update(anyString(), eq(TENANT), any(UUID.class), eq(INSTITUTION),
                eq(REVISION), eq(APPROVAL), eq("APPROVED"), any(String.class), eq(APPROVER));
    }

    @Test
    @DisplayName("A rejected salary change receives a final rejection and never an approval outcome")
    void rejectedDecisionIsAppendedAsRejected() throws Exception {
        stubRevision();
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(TENANT), eq(REVISION))).thenReturn(0);

        handler.apply(TENANT, approval(), false, APPROVER);

        verify(jdbc).update(anyString(), eq(TENANT), any(UUID.class), eq(INSTITUTION),
                eq(REVISION), eq(APPROVAL), eq("REJECTED"), any(String.class), eq(APPROVER));
    }

    @Test
    @DisplayName("The salary change requester cannot approve their own revision")
    void requesterCannotApproveOwnSalaryRevision() throws Exception {
        stubRevision();

        assertThrows(BusinessRuleViolationException.class,
                () -> handler.apply(TENANT, approval(), true, REQUESTER));

        verify(jdbc, never()).update(anyString(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    private void stubRevision() throws Exception {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq(TENANT), eq(REVISION)))
                .thenAnswer(invocation -> {
                    @SuppressWarnings("unchecked")
                    ResultSetExtractor<Object> extractor = invocation.getArgument(1);
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.next()).thenReturn(true);
                    when(rs.getObject("staff_salary_assignment_id", UUID.class)).thenReturn(REVISION);
                    when(rs.getObject("institution_id", UUID.class)).thenReturn(INSTITUTION);
                    when(rs.getObject("approval_request_id", UUID.class)).thenReturn(APPROVAL);
                    when(rs.getObject("created_by", UUID.class)).thenReturn(REQUESTER);
                    return extractor.extractData(rs);
                });
    }

    private ApprovalRequest approval() {
        return ApprovalRequest.builder()
                .id(new ApprovalRequestId(TENANT, APPROVAL))
                .institutionId(INSTITUTION)
                .processCode("SALARY_CHANGE_SCHOOL")
                .subjectType("SALARY_CHANGE_REQUEST")
                .subjectId(REVISION)
                .requestedByUserId(REQUESTER)
                .build();
    }
}
