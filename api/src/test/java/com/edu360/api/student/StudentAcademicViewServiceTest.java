package com.edu360.api.student;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class StudentAcademicViewServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final TeacherSectionAccess teachers = mock(TeacherSectionAccess.class);
    private final StudentAcademicViewService service = new StudentAcademicViewService(jdbc, permissions, teachers);
    private final UUID tenant = UUID.randomUUID();
    private final UUID student = UUID.randomUUID();
    private final TenantPrincipal actor = mock(TenantPrincipal.class);

    @SuppressWarnings("unchecked")
    private void studentIsIn(UUID institution) {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq(tenant), eq(student))).thenReturn(institution);
    }

    @Test
    void unknownStudentIsNotFound() {
        studentIsIn(null);
        assertThrows(ResourceNotFoundException.class, () -> service.attendance(tenant, actor, student));
    }

    @Test
    void noPermissionReadsNothing() {
        studentIsIn(UUID.randomUUID());
        doThrow(new UnauthorizedException("denied")).when(permissions).authorize(any(), eq("RESULT_VIEW"), any(), any());
        assertThrows(UnauthorizedException.class, () -> service.results(tenant, actor, student));
        verify(jdbc, never()).queryForList(anyString(), any(Object[].class));
    }

    @Test
    void teacherWithOnlyBasicAccessIsRefused() {
        studentIsIn(UUID.randomUUID());
        when(teachers.isRestricted()).thenReturn(true);
        when(teachers.requireStudent(any(), any(), eq(student))).thenReturn(TeacherSectionAccess.Level.BASIC);
        assertThrows(UnauthorizedException.class, () -> service.attendance(tenant, actor, student));
        verify(permissions).authorize(any(), eq("ATTENDANCE_VIEW"), any(), any());
        verify(jdbc, never()).queryForMap(anyString(), any(Object[].class));
    }
}
