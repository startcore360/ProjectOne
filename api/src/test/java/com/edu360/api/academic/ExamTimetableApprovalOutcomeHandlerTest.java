package com.edu360.api.academic;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.exception.BusinessRuleViolationException;

class ExamTimetableApprovalOutcomeHandlerTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ExamTimetableApprovalOutcomeHandler handler = new ExamTimetableApprovalOutcomeHandler(jdbc);

    private ApprovalRequest request(String process, String subject) {
        ApprovalRequest r = new ApprovalRequest();
        r.setProcessCode(process);
        r.setSubjectType(subject);
        r.setSubjectId(UUID.randomUUID());
        return r;
    }

    @Test
    void supportsOnlyExamTimetableRequests() {
        assertTrue(handler.supports(request("EXAM_TIMETABLE", "EXAM_CYCLE")));
        assertFalse(handler.supports(request("PROMOTION", "PROMOTION_RUN")));
    }

    @Test
    void approvalSchedulesAndRejectionReturnsToDraft() {
        when(jdbc.update(any(String.class), any(Object[].class))).thenReturn(1);
        handler.apply(UUID.randomUUID(), request("EXAM_TIMETABLE", "EXAM_CYCLE"), true, UUID.randomUUID());
        verify(jdbc).update(any(String.class), eq("SCHEDULED"), eq(true), any(), any(), any());
        handler.apply(UUID.randomUUID(), request("EXAM_TIMETABLE", "EXAM_CYCLE"), false, UUID.randomUUID());
        verify(jdbc).update(any(String.class), eq("DRAFT"), eq(false), any(), any(), any());
    }

    @Test
    void failsWhenTheCycleIsNotWaiting() {
        when(jdbc.update(any(String.class), any(Object[].class))).thenReturn(0);
        assertThrows(BusinessRuleViolationException.class,
                () -> handler.apply(UUID.randomUUID(), request("EXAM_TIMETABLE", "EXAM_CYCLE"), true, UUID.randomUUID()));
    }
}
