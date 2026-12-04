package com.edu360.api.selfservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.Authentication;

class StaffLeaveCalendarControllerTest {
    @Test
    void calendarSupportsDepartmentAndClassTeacherFiltersAndReturnsDocumentScanState() {
        UUID tenantId = UUID.randomUUID(), institutionId = UUID.randomUUID(), userId = UUID.randomUUID();
        UUID staffId = UUID.randomUUID(), fileId = UUID.randomUUID();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        TenantPrincipal principal = new TenantPrincipal(tenantId, userId, UserType.STAFF, "Admin", false);
        Authentication authentication = mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(principal);
        StaffLeaveCalendarController.StaffAwayResponse row = new StaffLeaveCalendarController.StaffAwayResponse(
                staffId, "Staff Member", "Teacher", LocalDate.of(2026, 11, 5),
                LocalDate.of(2026, 11, 6), fileId, "PENDING");
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of(row));
        StaffLeaveCalendarController controller = new StaffLeaveCalendarController(jdbc, permissions);

        var response = controller.away(tenantId, institutionId,
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
                UUID.randomUUID(), true, authentication);

        assertThat(response.getBody()).containsExactly(row);
        verify(permissions).authorize(new RbacPrincipal(tenantId, userId), "STAFF_RECORD_VIEW",
                RbacScope.institution(institutionId), RbacTarget.NONE);
        org.mockito.ArgumentCaptor<String> sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class), any(Object[].class));
        assertThat(sql.getValue()).contains("department_id", "class_teacher_assignment", "document_file_id", "scan_status");
    }
}
