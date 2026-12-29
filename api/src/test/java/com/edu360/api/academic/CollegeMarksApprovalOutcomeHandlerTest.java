package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** UD-47: what the final decision does to the marks of one college section. */
class CollegeMarksApprovalOutcomeHandlerTest {
    private final UUID tenant = UUID.randomUUID(), submission = UUID.randomUUID(), actor = UUID.randomUUID();
    private final UUID schedule = UUID.randomUUID(), section = UUID.randomUUID(), session = UUID.randomUUID();
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final CollegeMarksApprovalOutcomeHandler handler = new CollegeMarksApprovalOutcomeHandler(jdbc);

    private ApprovalRequest request(String process, String status) {
        ApprovalRequest r = new ApprovalRequest();
        r.setId(new ApprovalRequestId(tenant, UUID.randomUUID()));
        r.setProcessCode(process);
        r.setSubjectType(SchoolMarksSubmissionService.SUBJECT_TYPE);
        r.setSubjectId(submission);
        r.setStatus(status);
        return r;
    }

    @BeforeEach
    void waiting() {
        when(jdbc.queryForList(contains("exam_paper_submission"), any(Object[].class)))
                .thenReturn(List.of(Map.of("exam_schedule_id", schedule, "section_id", section, "academic_session_id", session)));
        when(jdbc.update(contains("UPDATE app.exam_paper_submission"), any(Object[].class))).thenReturn(1);
    }

    @Test
    void takesOnlyCollegeAndOutsideMarks() {
        assertThat(handler.supports(request("MARKS_COLLEGE", "PENDING"))).isTrue();
        assertThat(handler.supports(request("MARKS_EXTERNAL", "PENDING"))).isTrue();
        assertThat(handler.supports(request("MARKS_SCHOOL", "PENDING"))).isFalse();
    }

    @Test
    void approvalApprovesTheSectionsMarks() {
        handler.apply(tenant, request("MARKS_COLLEGE", "APPROVED"), true, actor);
        verify(jdbc).update(contains("UPDATE app.exam_mark"), eq("APPROVED"), isNull(), eq(actor), eq(tenant), eq(schedule), eq(tenant),
                eq(section), eq(session));
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendingBackGivesTheReason() {
        when(jdbc.query(contains("approval_step"), any(RowMapper.class), any(Object[].class))).thenReturn(List.of("Total is wrong"));
        handler.apply(tenant, request("MARKS_EXTERNAL", "REJECTED"), false, actor);
        verify(jdbc).update(contains("UPDATE app.exam_mark"), eq("REJECTED"), eq("Total is wrong"), eq(actor), eq(tenant), eq(schedule),
                eq(tenant), eq(section), eq(session));
    }

    @Test
    void takingItBackLeavesTheMarksAsTheyWere() {
        handler.apply(tenant, request("MARKS_COLLEGE", "CANCELLED"), false, actor);
        verify(jdbc, never()).update(contains("UPDATE app.exam_mark"), any(Object[].class));
    }

    @Test
    void aSubmissionThatIsAlreadyClosedIsRefused() {
        when(jdbc.update(contains("UPDATE app.exam_paper_submission"), any(Object[].class))).thenReturn(0);
        assertThatThrownBy(() -> handler.apply(tenant, request("MARKS_COLLEGE", "APPROVED"), true, actor))
                .isInstanceOf(BusinessRuleViolationException.class);
        verify(jdbc, never()).update(contains("UPDATE app.exam_mark"), any(Object[].class));
    }
}
