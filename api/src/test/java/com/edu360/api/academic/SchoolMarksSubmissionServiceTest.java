package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** Retest 22 Dec: a teacher sends a school paper for approval, one request per section (MARKS_SCHOOL). */
class SchoolMarksSubmissionServiceTest {
    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID schedule = UUID.randomUUID();
    private final UUID section = UUID.randomUUID();
    private final UUID teacher = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, teacher, null, "Teacher", false);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);
    private final SchoolMarksSubmissionService service = new SchoolMarksSubmissionService(jdbc, perms);

    @BeforeEach
    void context() {
        TenantContext.set(tenant, IsolationMode.SHARED, null, "ALL", Set.of(institution), "SUBJECT_TEACHER",
                ScopeType.INSTITUTION);
    }

    @AfterEach
    void clear() { TenantContext.clear(); }

    private void paperIs(String type) {
        Map<String, Object> p = new HashMap<>();
        p.put("exam_schedule_id", schedule);
        p.put("institution_id", institution);
        p.put("course_offering_id", UUID.randomUUID());
        p.put("class_id", UUID.randomUUID());
        p.put("academic_session_id", UUID.randomUUID());
        p.put("institution_type", type);
        p.put("subject_name", "English");
        p.put("class_name", "Grade 1");
        p.put("cycle_name", "Term 1");
        when(jdbc.queryForList(contains("FROM app.exam_schedule es"), any(Object[].class))).thenReturn(List.of(p));
    }

    private void sectionHasMissing(int missing) {
        Map<String, Object> s = new HashMap<>();
        s.put("section_id", section);
        s.put("section_name", "A");
        s.put("students", 3L);
        s.put("missing", (long) missing);
        s.put("approved", 0L);
        when(jdbc.queryForList(contains("FROM app.section s"), any(Object[].class))).thenReturn(List.of(s));
        when(jdbc.queryForList(contains("ORDER BY ps.created_at DESC"), any(Object[].class))).thenReturn(List.of());
        when(jdbc.queryForObject(contains("subject_allocation"), eq(Integer.class), any(Object[].class))).thenReturn(1);
        teaches(section);
    }

    /** CT-21: the sections the teacher teaches this paper's subject to. */
    @SuppressWarnings("unchecked")
    private void teaches(UUID... sections) {
        when(jdbc.query(contains("subject_allocation"), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of((Object[]) sections));
    }

    @SuppressWarnings("unchecked")
    private void classTeacherIs(UUID who) {
        when(jdbc.query(contains("class_teacher_assignment"), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of(who));
    }

    @Test
    void aCollegeCannotSendAPaperThisWay() {
        paperIs("COLLEGE");
        assertThatThrownBy(() -> service.submit(tenant, actor, schedule))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("for schools");
    }

    @Test
    void aSectionWithMissingMarksIsNotSent() {
        paperIs("SCHOOL");
        sectionHasMissing(1);
        assertThatThrownBy(() -> service.submit(tenant, actor, schedule))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("1 student has no mark yet");
        verify(jdbc, never()).update(contains("INSERT INTO app.approval_request"), any(Object[].class));
    }

    @Test
    void aSubjectTeachersPaperGoesToTheClassTeacherFirst() {
        paperIs("SCHOOL");
        sectionHasMissing(0);
        UUID classTeacher = UUID.randomUUID();
        classTeacherIs(classTeacher);

        Map<String, Object> result = service.submit(tenant, actor, schedule);

        assertThat((List<?>) result.get("sent")).hasSize(1);
        verify(jdbc).update(contains("INSERT INTO app.approval_request"), any(), any(), eq(institution),
                eq("MARKS_SCHOOL"), eq("EXAM_PAPER_SUBMISSION"), any(), eq(teacher), eq("SUBJECT_TEACHER"),
                eq(1), any(), any(), any(), any());
        verify(jdbc).update(contains("'PENDING',?,?,?,?,1)"), any(), any(), any(), eq("CLASS_TEACHER"),
                eq(classTeacher), any(), any(), any(), any());
        verify(jdbc).update(contains("INSERT INTO app.exam_paper_submission"), any(Object[].class));
    }

    @Test
    void theClassTeachersOwnSubjectSkipsStraightToThePrincipal() {
        paperIs("SCHOOL");
        sectionHasMissing(0);
        classTeacherIs(teacher);

        service.submit(tenant, actor, schedule);

        verify(jdbc).update(contains("INSERT INTO app.approval_request"), any(), any(), any(), any(), any(), any(),
                any(), any(), eq(2), any(), any(), any(), any());
        verify(jdbc).update(contains("'SKIPPED'"), any(Object[].class));
    }

    @Test
    void aSectionWithoutAClassTeacherIsNotSent() {
        paperIs("SCHOOL");
        sectionHasMissing(0);
        when(jdbc.query(contains("class_teacher_assignment"), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());
        assertThatThrownBy(() -> service.submit(tenant, actor, schedule))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("no class teacher");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    /** CT-21: one paper, two sections; only the section the teacher teaches is sent. */
    @Test
    void onlyTheTaughtSectionIsSent() {
        paperIs("SCHOOL");
        twoSections();
        classTeacherIs(UUID.randomUUID());

        Map<String, Object> result = service.submit(tenant, actor, schedule);

        assertThat((List<?>) result.get("sent")).singleElement().asString().startsWith("Grade 1-A");
        verify(jdbc).update(contains("INSERT INTO app.exam_paper_submission"), any(Object[].class));
    }

    @Test
    void aTeacherWhoTeachesNoneOfTheSectionsCannotSend() {
        paperIs("SCHOOL");
        twoSections();
        teaches();

        assertThatThrownBy(() -> service.submit(tenant, actor, schedule))
                .isInstanceOf(BusinessRuleViolationException.class)
                .extracting("errorCode").isEqualTo("MARKS_SECTION_NOT_TAUGHT");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void statusShowsATeacherOnlyTheSectionsTheyTeach() {
        paperIs("SCHOOL");
        twoSections();
        when(perms.can(any(), eq("EXAM_SCHEDULE_INTERNAL"), any(), any()))
                .thenReturn(PermissionDecision.deny("X", "not an exam controller"));

        Map<String, Object> result = service.status(tenant, actor, schedule);

        assertThat((List<?>) result.get("sections")).extracting("sectionId").containsExactly(section);
    }

    @Test
    void statusShowsAnExamControllerEverySection() {
        paperIs("SCHOOL");
        twoSections();
        teaches();
        when(perms.can(any(), eq("EXAM_SCHEDULE_INTERNAL"), any(), any())).thenReturn(PermissionDecision.allow());

        Map<String, Object> result = service.status(tenant, actor, schedule);

        assertThat((List<?>) result.get("sections")).hasSize(2);
    }

    private void twoSections() {
        sectionHasMissing(0);
        List<Map<String, Object>> rows = new java.util.ArrayList<>();
        for (Object[] s : new Object[][] {{section, "A"}, {UUID.randomUUID(), "B"}}) {
            rows.add(Map.of("section_id", s[0], "section_name", s[1], "students", 3L, "missing", 0L, "approved", 0L));
        }
        when(jdbc.queryForList(contains("FROM app.section s"), any(Object[].class))).thenReturn(rows);
    }
}
