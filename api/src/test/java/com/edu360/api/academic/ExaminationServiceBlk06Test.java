package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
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
 * BLK-06: a school approves entered marks in one tier — the Principal (or exam in-charge) decides, the
 * subject teacher who entered them cannot, and the single-tier path is refused for a college.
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
    void principalApprovesSchoolMarks() {
        JdbcTemplate jdbc = jdbcForSchool("SCHOOL");
        PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);

        new ExaminationService(jdbc, perms).principalApproveMarks(tenant, principal, markId, "APPROVED", null);

        verify(perms).authorize(any(), eq("MARKS_APPROVE_PRINCIPAL"), any(), any());
        verify(jdbc).update(contains("UPDATE app.exam_mark"), eq("APPROVED"), isNull(),
                eq(principal.userAccountId()), eq(tenant), eq(markId));
    }

    @Test
    void theTeacherWhoEnteredMarksCannotApproveThem() {
        JdbcTemplate jdbc = jdbcForSchool("SCHOOL");
        PermissionEvaluatorService perms = mock(PermissionEvaluatorService.class);
        TenantPrincipal sameTeacher = new TenantPrincipal(tenant, entryTeacher, null, "Teacher", false);

        assertThatThrownBy(() -> new ExaminationService(jdbc, perms)
                .principalApproveMarks(tenant, sameTeacher, markId, "APPROVED", null))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("cannot approve");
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
