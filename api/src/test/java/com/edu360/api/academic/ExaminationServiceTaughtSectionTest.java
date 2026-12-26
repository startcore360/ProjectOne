package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;

/** CT-21: a teacher enters and reads marks only for the sections they teach; an exam controller is not limited. */
class ExaminationServiceTaughtSectionTest {
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), schedule = UUID.randomUUID();
    private final UUID student = UUID.randomUUID(), courseOffering = UUID.randomUUID(), session = UUID.randomUUID();
    private final UUID classId = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, UUID.randomUUID(), null, "Teacher", false);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);
    private final ExaminationService service = new ExaminationService(jdbc, perms);

    @BeforeEach
    void setUp() {
        Map<String, Object> offering = new HashMap<>();
        offering.put("institution_id", institution);
        offering.put("course_offering_id", courseOffering);
        offering.put("class_id", classId);
        offering.put("semester_id", null);
        offering.put("academic_session_id", session);
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(offering);
        // allocated to the subject, and the student is in the paper's class
        when(jdbc.queryForObject(argThat((String s) -> s != null && s.contains("subject_allocation")
                && !s.contains("student_enrollment")), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(contains("JOIN app.section s"), eq(Integer.class), any(Object[].class))).thenReturn(1);
    }

    private void examController(boolean yes) {
        when(perms.can(any(), eq("EXAM_SCHEDULE_INTERNAL"), any(), any()))
                .thenReturn(yes ? PermissionDecision.allow() : PermissionDecision.deny("X", "no"));
    }

    private ExaminationService.MarksEntryRequest request() {
        return new ExaminationService.MarksEntryRequest(schedule, student, new BigDecimal("50"), false, null);
    }

    @Test
    void aTeacherCannotEnterMarksForAnotherSection() {
        examController(false);
        // the taught-section count stays 0

        assertThatThrownBy(() -> service.enterMarks(tenant, actor, request()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .extracting("errorCode").isEqualTo("MARKS_SECTION_NOT_TAUGHT");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void anExamControllerIsNotLimitedToTaughtSections() {
        examController(true);
        // stop at the next rule, so this shows the section check was passed over
        when(jdbc.queryForObject(contains("exam_paper_submission"), eq(Integer.class), any(Object[].class)))
                .thenReturn(1);

        assertThatThrownBy(() -> service.enterMarks(tenant, actor, request()))
                .hasMessageContaining("sent for approval");
        verify(jdbc, never()).queryForObject(contains("al.subject_group_id"), eq(Integer.class), any(Object[].class));
    }

    private void verifySheetLimit(boolean limited) {
        verify(jdbc).queryForList(contains("al.subject_group_id"), eq(schedule), eq(tenant), eq(institution),
                eq(session), eq(classId), eq(classId), eq(null), eq(null), eq(limited), eq(courseOffering),
                eq(actor.userAccountId()));
    }

    @Test
    void theMarksSheetIsLimitedForATeacher() {
        examController(false);

        assertThat(service.marksSheet(tenant, actor, schedule)).containsKey("students");

        verifySheetLimit(true);
    }

    @Test
    void theMarksSheetIsNotLimitedForAnExamController() {
        examController(true);

        service.marksSheet(tenant, actor, schedule);

        verifySheetLimit(false);
    }
}
