package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.exception.BusinessRuleViolationException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** Retest 22 Dec: what a final school marks decision does to the paper's marks. */
class SchoolMarksApprovalOutcomeHandlerTest {
    private final UUID tenant = UUID.randomUUID();
    private final UUID submission = UUID.randomUUID();
    private final UUID schedule = UUID.randomUUID();
    private final UUID section = UUID.randomUUID();
    private final UUID session = UUID.randomUUID();
    private final UUID actor = UUID.randomUUID();
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final SchoolMarksApprovalOutcomeHandler handler = new SchoolMarksApprovalOutcomeHandler(jdbc);

    private ApprovalRequest request(String status) {
        ApprovalRequest r = new ApprovalRequest();
        r.setId(new ApprovalRequestId(tenant, UUID.randomUUID()));
        r.setProcessCode("MARKS_SCHOOL");
        r.setSubjectType(SchoolMarksSubmissionService.SUBJECT_TYPE);
        r.setSubjectId(submission);
        r.setStatus(status);
        return r;
    }

    private void submissionIs(String status) {
        Map<String, Object> row = new HashMap<>();
        row.put("exam_schedule_id", schedule);
        row.put("section_id", section);
        row.put("status", status);
        row.put("academic_session_id", session);
        when(jdbc.queryForList(contains("exam_paper_submission"), any(Object[].class))).thenReturn(List.of(row));
    }

    @Test
    void supportsOnlySchoolPaperSubmissions() {
        assertThat(handler.supports(request("PENDING"))).isTrue();
        ApprovalRequest other = request("PENDING");
        other.setProcessCode("EXAM_TIMETABLE");
        assertThat(handler.supports(other)).isFalse();
    }

    @Test
    void approvalApprovesTheSectionsMarks() {
        submissionIs("SUBMITTED");
        handler.apply(tenant, request("APPROVED"), true, actor);

        verify(jdbc).update(contains("UPDATE app.exam_paper_submission"), eq("APPROVED"), isNull(), eq(actor), eq(actor),
                eq(tenant), eq(submission));
        verify(jdbc).update(contains("SET status = 'APPROVED'"), eq(actor), eq(tenant), eq(schedule), eq(tenant),
                eq(section), eq(session));
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendingBackRejectsTheMarksWithTheReason() {
        submissionIs("SUBMITTED");
        when(jdbc.query(contains("approval_step"), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of("Kabir's maths total is wrong"));
        handler.apply(tenant, request("REJECTED"), false, actor);

        verify(jdbc).update(contains("UPDATE app.exam_paper_submission"), eq("REJECTED"),
                eq("Kabir's maths total is wrong"), eq(actor), eq(actor), eq(tenant), eq(submission));
        verify(jdbc).update(contains("SET status = 'REJECTED'"), eq("Kabir's maths total is wrong"), eq(actor),
                eq(tenant), eq(schedule), eq(tenant), eq(section), eq(session));
    }

    @Test
    void cancellingLeavesTheMarksAlone() {
        submissionIs("SUBMITTED");
        handler.apply(tenant, request("CANCELLED"), false, actor);

        verify(jdbc).update(contains("UPDATE app.exam_paper_submission"), eq("CANCELLED"), isNull(), isNull(), eq(actor),
                eq(tenant), eq(submission));
        verify(jdbc, never()).update(contains("app.exam_mark"), any(Object[].class));
    }

    @Test
    void refusesWhenThePaperIsNoLongerWaiting() {
        submissionIs("APPROVED");
        assertThatThrownBy(() -> handler.apply(tenant, request("APPROVED"), true, actor))
                .isInstanceOf(BusinessRuleViolationException.class);
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }
}
