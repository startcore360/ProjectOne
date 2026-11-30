package com.edu360.api.student;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.governance.service.NoDuesVerificationService;

class StudentRecordCorrectionApprovalOutcomeHandlerTest {
    @Test
    void approvalDoesNotProceedWhileDuesRemainAndNoOverrideExists() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        NoDuesVerificationService noDues=mock(NoDuesVerificationService.class);
        StudentRecordCorrectionApprovalOutcomeHandler handler=
                new StudentRecordCorrectionApprovalOutcomeHandler(jdbc,noDues);
        UUID tenant=UUID.randomUUID(),student=UUID.randomUUID(),requestId=UUID.randomUUID(),reviewer=UUID.randomUUID();
        when(jdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of(
                "student_profile_id",student,"request_type","RECORD_CORRECTION",
                "status","REQUESTED","no_dues_result","DUES_PENDING"));
        when(noDues.verifyClearance(student)).thenReturn(new NoDuesVerificationService.ClearanceResult(
                student,UUID.randomUUID(),false,"DUES_PENDING",List.of()));
        ApprovalRequest request=ApprovalRequest.builder()
                .subjectType("CERTIFICATE_REQUEST").subjectId(requestId).build();

        assertThatThrownBy(()->handler.apply(tenant,request,true,reviewer))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("outstanding dues");

        verify(jdbc,never()).update(anyString(),any(Object[].class));
    }

    @Test
    void approvalMarksTheRequestApprovedOnlyAfterClearancePasses() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        NoDuesVerificationService noDues=mock(NoDuesVerificationService.class);
        StudentRecordCorrectionApprovalOutcomeHandler handler=
                new StudentRecordCorrectionApprovalOutcomeHandler(jdbc,noDues);
        UUID tenant=UUID.randomUUID(),student=UUID.randomUUID(),requestId=UUID.randomUUID(),reviewer=UUID.randomUUID();
        when(jdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of(
                "student_profile_id",student,"request_type","RECORD_CORRECTION",
                "status","REQUESTED","no_dues_result","CLEAR"));
        when(noDues.verifyClearance(student)).thenReturn(new NoDuesVerificationService.ClearanceResult(
                student,UUID.randomUUID(),true,"CLEAR",List.of()));
        when(jdbc.update(contains("UPDATE app.certificate_request"),any(Object[].class))).thenReturn(1);
        ApprovalRequest request=ApprovalRequest.builder()
                .subjectType("CERTIFICATE_REQUEST").subjectId(requestId).build();

        handler.apply(tenant,request,true,reviewer);

        verify(jdbc).update(contains("status='APPROVED'"),any(Object[].class));
    }
}
