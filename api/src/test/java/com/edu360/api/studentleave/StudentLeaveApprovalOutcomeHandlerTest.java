package com.edu360.api.studentleave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.exception.BusinessRuleViolationException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** Final decision of a student leave: status, and attendance relabelled only on approval. */
class StudentLeaveApprovalOutcomeHandlerTest {
    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID ACTOR = UUID.randomUUID();
    private JdbcTemplate jdbc;
    private StudentLeaveApprovalOutcomeHandler handler;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        handler = new StudentLeaveApprovalOutcomeHandler(jdbc);
    }

    private ApprovalRequest request(String process, String status) {
        return ApprovalRequest.builder().id(new ApprovalRequestId(TENANT, UUID.randomUUID()))
                .processCode(process).subjectType("LEAVE_REQUEST").subjectId(UUID.randomUUID())
                .requestedByUserId(UUID.randomUUID()).status(status).createdBy(ACTOR).updatedBy(ACTOR).build();
    }

    private void leaveStatus(String status) {
        when(jdbc.query(anyString(), ArgumentMatchers.<RowMapper<String>>any(), any(), any())).thenReturn(List.of(status));
    }

    @Test
    void supportsOnlyStudentLeave() {
        assertThat(handler.supports(request("STUDENT_LEAVE_COLLEGE", "PENDING"))).isTrue();
        assertThat(handler.supports(request("STUDENT_LEAVE_SCHOOL", "PENDING"))).isTrue();
        assertThat(handler.supports(request("FACULTY_LEAVE_COLLEGE", "PENDING"))).isFalse();
    }

    @Test
    void approvedMarksTheLeaveAndTheAttendance() {
        leaveStatus("PENDING");
        ApprovalRequest r = request("STUDENT_LEAVE_COLLEGE", "APPROVED");
        handler.apply(TENANT, r, true, ACTOR);
        verify(jdbc).update(anyString(), eq("APPROVED"), eq(ACTOR), eq(TENANT), eq(r.getSubjectId()));
        verify(jdbc).queryForObject(eq("SELECT app.fn_student_leave_apply_attendance(?,?,?)"), eq(Integer.class),
                eq(TENANT), eq(r.getSubjectId()), eq(ACTOR));
    }

    @Test
    void rejectedLeavesAttendanceAlone() {
        leaveStatus("PENDING");
        ApprovalRequest r = request("STUDENT_LEAVE_SCHOOL", "REJECTED");
        handler.apply(TENANT, r, false, ACTOR);
        verify(jdbc).update(anyString(), eq("REJECTED"), eq(ACTOR), eq(TENANT), eq(r.getSubjectId()));
        verify(jdbc, never()).queryForObject(eq("SELECT app.fn_student_leave_apply_attendance(?,?,?)"), eq(Integer.class),
                any(), any(), any());
    }

    @Test
    void cancelledFromMyRequestsBecomesCancelled() {
        leaveStatus("PENDING");
        ApprovalRequest r = request("STUDENT_LEAVE_SCHOOL", "CANCELLED");
        handler.apply(TENANT, r, false, ACTOR);
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("status='CANCELLED'"), eq(ACTOR), eq(ACTOR), eq(TENANT),
                eq(r.getSubjectId()));
    }

    @Test
    void notPendingIsRefused() {
        leaveStatus("CANCELLED");
        assertThatThrownBy(() -> handler.apply(TENANT, request("STUDENT_LEAVE_SCHOOL", "APPROVED"), true, ACTOR))
                .isInstanceOf(BusinessRuleViolationException.class);
    }
}
