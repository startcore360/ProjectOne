package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;

class ExaminationServiceBlk05Test {

    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID scheduleId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, UUID.randomUUID(), null, "Teacher", false);

    private Map<String, Object> offering() {
        Map<String, Object> m = new HashMap<>();
        m.put("institution_id", institution);
        m.put("course_offering_id", UUID.randomUUID());
        m.put("class_id", UUID.randomUUID());
        m.put("semester_id", null);
        m.put("academic_session_id", UUID.randomUUID());
        return m;
    }

    private ExaminationService.MarksEntryRequest request() {
        return new ExaminationService.MarksEntryRequest(scheduleId, studentId, new BigDecimal("50"), false, null);
    }

    @Test
    void refusesWhenTheTeacherIsNotAllocatedToTheSubject() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(offering());
        when(perms.can(any(), eq("EXAM_SCHEDULE_INTERNAL"), any(), any()))
                .thenReturn(PermissionDecision.deny("X", "not an exam controller"));
        when(jdbc.queryForObject(contains("subject_allocation"), eq(Integer.class), any(Object[].class)))
                .thenReturn(0);

        assertThatThrownBy(() -> new ExaminationService(jdbc, perms).enterMarks(tenant, actor, request()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("allocated to teach");
    }

    @Test
    void refusesWhenTheStudentIsNotInThePapersClass() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(offering());
        when(perms.can(any(), eq("EXAM_SCHEDULE_INTERNAL"), any(), any()))
                .thenReturn(PermissionDecision.deny("X", "not an exam controller"));
        when(jdbc.queryForObject(contains("subject_allocation"), eq(Integer.class), any(Object[].class)))
                .thenReturn(1);
        when(jdbc.queryForObject(contains("student_enrollment"), eq(Integer.class), any(Object[].class)))
                .thenReturn(0);

        assertThatThrownBy(() -> new ExaminationService(jdbc, perms).enterMarks(tenant, actor, request()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("not in the class");
    }

    @Test
    void marksSheetReturnsTheClassRosterWhenTheTeacherIsAllocated() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(offering());
        when(perms.can(any(), eq("EXAM_SCHEDULE_INTERNAL"), any(), any()))
                .thenReturn(PermissionDecision.deny("X", "not an exam controller"));
        when(jdbc.queryForObject(contains("subject_allocation"), eq(Integer.class), any(Object[].class)))
                .thenReturn(1);
        when(jdbc.queryForObject(contains("max_marks"), eq(BigDecimal.class), any(Object[].class)))
                .thenReturn(new BigDecimal("100"));
        Map<String, Object> row = new HashMap<>();
        row.put("student_profile_id", studentId);
        row.put("student_name", "Asha Rao");
        row.put("marks_obtained", new BigDecimal("72"));
        when(jdbc.queryForList(contains("student_enrollment"), any(Object[].class)))
                .thenReturn(java.util.List.of(row));

        Map<String, Object> sheet = new ExaminationService(jdbc, perms).marksSheet(tenant, actor, scheduleId);

        org.assertj.core.api.Assertions.assertThat(sheet).containsEntry("maxMarks", new BigDecimal("100"));
        @SuppressWarnings("unchecked")
        java.util.List<Map<String, Object>> students = (java.util.List<Map<String, Object>>) sheet.get("students");
        org.assertj.core.api.Assertions.assertThat(students).hasSize(1);
        org.assertj.core.api.Assertions.assertThat(students.get(0)).containsEntry("student_name", "Asha Rao");
    }

    @Test
    void marksSheetRefusesATeacherNotAllocatedToTheSubject() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(offering());
        when(perms.can(any(), eq("EXAM_SCHEDULE_INTERNAL"), any(), any()))
                .thenReturn(PermissionDecision.deny("X", "not an exam controller"));
        when(jdbc.queryForObject(contains("subject_allocation"), eq(Integer.class), any(Object[].class)))
                .thenReturn(0);

        assertThatThrownBy(() -> new ExaminationService(jdbc, perms).marksSheet(tenant, actor, scheduleId))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("allocated to teach");
    }

    @Test
    void anExamControllerSkipsTheSubjectAllocationCheck() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(offering());
        when(perms.can(any(), eq("EXAM_SCHEDULE_INTERNAL"), any(), any())).thenReturn(PermissionDecision.allow());
        // Subject-allocation query must never run for an exam controller.
        lenient().when(jdbc.queryForObject(contains("subject_allocation"), eq(Integer.class), any(Object[].class)))
                .thenThrow(new AssertionError("subject allocation must not be checked for an exam controller"));
        when(jdbc.queryForObject(contains("student_enrollment"), eq(Integer.class), any(Object[].class)))
                .thenReturn(0);

        assertThatThrownBy(() -> new ExaminationService(jdbc, perms).enterMarks(tenant, actor, request()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("not in the class");
    }

    @Test
    void marksCannotChangeOnceTheSectionsPaperIsSentForApproval() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(offering());
        when(perms.can(any(), eq("EXAM_SCHEDULE_INTERNAL"), any(), any()))
                .thenReturn(PermissionDecision.deny("X", "not an exam controller"));
        when(jdbc.queryForObject(contains("subject_allocation"), eq(Integer.class), any(Object[].class)))
                .thenReturn(1);
        when(jdbc.queryForObject(contains("student_enrollment"), eq(Integer.class), any(Object[].class)))
                .thenReturn(1);
        when(jdbc.queryForObject(contains("exam_paper_submission"), eq(Integer.class), any(Object[].class)))
                .thenReturn(1);

        assertThatThrownBy(() -> new ExaminationService(jdbc, perms).enterMarks(tenant, actor, request()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("sent for approval");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void paperListFlagsWhetherTheCallerMayEnterMarks() {
        // RT-02d: a teacher with MARKS_ENTER who is not an exam controller gets can_enter_marks from their own
        // subject allocation (the query is told: marks-enter = true, exam-controller = false, this user).
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);
        UUID cycleId = UUID.randomUUID();
        when(jdbc.query(contains("FROM app.exam_cycle"), any(ResultSetExtractor.class), any(Object[].class)))
                .thenReturn(institution);
        when(perms.can(any(), eq("MARKS_ENTER"), any(), any())).thenReturn(PermissionDecision.allow());
        lenient().when(perms.can(any(), eq("EXAM_VIEW"), any(), any())).thenReturn(PermissionDecision.deny("X", "no"));
        when(perms.can(any(), eq("EXAM_SCHEDULE_INTERNAL"), any(), any()))
                .thenReturn(PermissionDecision.deny("X", "not an exam controller"));

        new ExaminationService(jdbc, perms).schedules(tenant, actor, cycleId);

        verify(jdbc).queryForList(contains("AS can_enter_marks"),
                eq(true), eq(false), eq(actor.userAccountId()), eq(tenant), eq(cycleId),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull(), eq(actor.userAccountId()));
    }
}
