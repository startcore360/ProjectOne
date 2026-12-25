package com.edu360.api.academic.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.approval.ApprovalRequest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class AttendanceCorrectionApprovalOutcomeHandlerTest {
    @Mock JdbcTemplate jdbc;
    @InjectMocks AttendanceCorrectionApprovalOutcomeHandler handler;

    @Test
    void approvedCorrectionNotifiesTheParentMessagePort() {
        UUID tenantId=UUID.randomUUID();
        UUID requestId=UUID.randomUUID();
        UUID approver=UUID.randomUUID();
        UUID institution=UUID.randomUUID();
        UUID session=UUID.randomUUID();
        UUID enrollment=UUID.randomUUID();
        ApprovalRequest request=ApprovalRequest.builder()
                .subjectType("ATTENDANCE_CORRECTION_REQUEST")
                .subjectId(requestId)
                .build();
        AttendanceMessagePort port=mock(AttendanceMessagePort.class);
        handler.setMessagePort(port);
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(0);
        when(jdbc.update(contains("UPDATE app.attendance_correction_request"),any(Object[].class))).thenReturn(1);
        when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(Map.of(
                "institution_id",institution,"attendance_session_id",session,"enrollment_id",enrollment)));

        handler.apply(tenantId,request,true,approver);

        verify(port).attendanceRecorded(tenantId,institution,session,List.of(enrollment));
    }

    @Test
    void rejectedCorrectionNeverActivatesTheApprovedOverlay() {
        UUID tenantId=UUID.randomUUID();
        UUID requestId=UUID.randomUUID();
        UUID reviewer=UUID.randomUUID();
        ApprovalRequest request=ApprovalRequest.builder()
                .subjectType("ATTENDANCE_CORRECTION_REQUEST")
                .subjectId(requestId)
                .build();

        handler.apply(tenantId,request,false,reviewer);

        verify(jdbc).update(contains("UPDATE app.attendance_correction_request"),any(Object[].class));
        verify(jdbc,never()).queryForObject(anyString(),eq(Integer.class),any(Object[].class));
        verify(jdbc,never()).queryForList(anyString(),any(Object[].class));
    }

    @Test
    void approvalActivatesOverlayWithoutUpdatingOriginalAttendanceEntry() {
        UUID tenantId=UUID.randomUUID();
        UUID requestId=UUID.randomUUID();
        UUID approver=UUID.randomUUID();
        ApprovalRequest request=ApprovalRequest.builder()
                .subjectType("ATTENDANCE_CORRECTION_REQUEST")
                .subjectId(requestId)
                .build();

        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(0);
        when(jdbc.update(contains("UPDATE app.attendance_correction_request"),any(Object[].class))).thenReturn(1);

        handler.apply(tenantId,request,true,approver);

        verify(jdbc).update(contains("UPDATE app.attendance_correction_request"),any(Object[].class));
        verify(jdbc,never()).update(contains("UPDATE app.attendance_entry"),any(Object[].class));
    }

    @Test
    void fn22WholeSessionCancelMarksTheSessionThenEveryEntryNotHeld() {
        UUID tenantId=UUID.randomUUID(),requestId=UUID.randomUUID(),approver=UUID.randomUUID();
        UUID institution=UUID.randomUUID(),session=UUID.randomUUID();
        ApprovalRequest request=ApprovalRequest.builder().subjectType("ATTENDANCE_CORRECTION_REQUEST").subjectId(requestId).build();
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(0);
        when(jdbc.update(contains("UPDATE app.attendance_correction_request"),any(Object[].class))).thenReturn(1);
        when(jdbc.queryForMap(contains("not_held_lines"),any(Object[].class))).thenReturn(Map.of(
                "institution_id",institution,"attendance_session_id",session,"lines",2L,"not_held_lines",2L,"entries",2L));

        handler.apply(tenantId,request,true,approver);

        org.mockito.InOrder order=org.mockito.Mockito.inOrder(jdbc);
        order.verify(jdbc).update(contains("UPDATE app.attendance_session SET held_status='NOT_HELD'"),eq(approver),eq(tenantId),eq(institution),eq(session));
        order.verify(jdbc).update(contains("UPDATE app.attendance_entry SET status='NOT_HELD'"),eq(approver),eq(tenantId),eq(institution),eq(session));
    }

    @Test
    void fn22AOneStudentCorrectionNeverTouchesTheSession() {
        UUID tenantId=UUID.randomUUID(),requestId=UUID.randomUUID(),approver=UUID.randomUUID();
        ApprovalRequest request=ApprovalRequest.builder().subjectType("ATTENDANCE_CORRECTION_REQUEST").subjectId(requestId).build();
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(0);
        when(jdbc.update(contains("UPDATE app.attendance_correction_request"),any(Object[].class))).thenReturn(1);
        when(jdbc.queryForMap(contains("not_held_lines"),any(Object[].class))).thenReturn(Map.of(
                "institution_id",UUID.randomUUID(),"attendance_session_id",UUID.randomUUID(),"lines",1L,"not_held_lines",0L,"entries",2L));

        handler.apply(tenantId,request,true,approver);

        verify(jdbc,never()).update(contains("UPDATE app.attendance_session"),any(Object[].class));
    }

    @Test
    void fn22StudentsAddedAfterTheRequestMakeItStale() {
        UUID tenantId=UUID.randomUUID(),requestId=UUID.randomUUID(),approver=UUID.randomUUID();
        ApprovalRequest request=ApprovalRequest.builder().subjectType("ATTENDANCE_CORRECTION_REQUEST").subjectId(requestId).build();
        when(jdbc.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(0);
        when(jdbc.update(contains("UPDATE app.attendance_correction_request"),any(Object[].class))).thenReturn(1);
        when(jdbc.queryForMap(contains("not_held_lines"),any(Object[].class))).thenReturn(Map.of(
                "institution_id",UUID.randomUUID(),"attendance_session_id",UUID.randomUUID(),"lines",2L,"not_held_lines",2L,"entries",3L));

        org.assertj.core.api.Assertions.assertThatThrownBy(()->handler.apply(tenantId,request,true,approver))
                .isInstanceOf(com.edu360.api.exception.BusinessRuleViolationException.class)
                .hasMessageContaining("Students were added");
    }
}
