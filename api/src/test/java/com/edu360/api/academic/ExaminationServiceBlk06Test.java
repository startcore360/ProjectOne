package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;

/**
 * BLK-06: a school no longer approves marks one at a time (they go paper by paper through Approvals), a school
 * cannot use the college course-teacher step, and the single-tier path is refused for a college.
 */
class ExaminationServiceBlk06Test {

    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID scheduleId = UUID.randomUUID();
    private final UUID markId = UUID.randomUUID();
    private final UUID entryTeacher = UUID.randomUUID();
    private final TenantPrincipal principal = new TenantPrincipal(tenant, UUID.randomUUID(), null, "Principal", false);

    private Map<String, Object> enteredMark() {
        Map<String, Object> m = new HashMap<>();
        m.put("exam_mark_id", markId);
        m.put("exam_schedule_id", scheduleId);
        m.put("status", "ENTERED");
        m.put("course_teacher_user_id", entryTeacher);
        return m;
    }

    @SuppressWarnings("unchecked")
    private JdbcTemplate jdbcForSchool(String institutionType) {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForMap(contains("FROM app.exam_mark"), any(Object[].class))).thenReturn(enteredMark());
        when(jdbc.query(contains("exam_schedule es"), any(ResultSetExtractor.class), any(Object[].class)))
                .thenReturn(institution);
        when(jdbc.query(contains("institution_type"), any(ResultSetExtractor.class), any(Object[].class)))
                .thenReturn(institutionType);
        return jdbc;
    }

    @Test
    void aSchoolMarkIsNoLongerApprovedOneAtATime() {
        // Retest 22 Dec: school marks go Class Teacher -> Principal in Approvals (MARKS_SCHOOL), paper by paper.
        JdbcTemplate jdbc = jdbcForSchool("SCHOOL");
        PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);

        assertThatThrownBy(() -> new ExaminationService(jdbc, perms)
                .principalApproveMarks(tenant, principal, markId, "APPROVED", null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("in Approvals");
        verify(jdbc, never()).update(contains("UPDATE app.exam_mark"), any(Object[].class));
    }

    @Test
    void aSchoolCannotUseTheCollegeCourseTeacherStep() {
        JdbcTemplate jdbc = jdbcForSchool("SCHOOL");
        PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);
        TenantPrincipal teacher = new TenantPrincipal(tenant, entryTeacher, null, "Teacher", false);

        assertThatThrownBy(() -> new ExaminationService(jdbc, perms).courseTeacherApprove(tenant, teacher, markId))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("straight to the Principal");
        verify(jdbc, never()).update(contains("MODERATION_PENDING"), any(Object[].class));
    }

    @Test
    void aCollegeCannotUseTheSingleTierPath() {
        JdbcTemplate jdbc = jdbcForSchool("COLLEGE");
        PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);
        lenient().when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        assertThatThrownBy(() -> new ExaminationService(jdbc, perms)
                .principalApproveMarks(tenant, principal, markId, "APPROVED", null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("for schools");
    }
}
