package com.edu360.api.campusops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class CommunicationGroupTargetingTest {
    @Test
    void parentGroupUsesOnlyActiveGuardianLinksAndChildInstitutionScopeAndRespectsOptOut() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        CampusOperationsService service = new CampusOperationsService(jdbc, permissions, mock(AuditLogService.class));
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID(), templateId = UUID.randomUUID(), audience = UUID.randomUUID();
        TenantPrincipal principal = new TenantPrincipal(tenant, sender, UserType.STAFF, "Coordinator", false);
        doNothing().when(permissions).authorize(any(RbacPrincipal.class), eq("MESSAGE_SEND"),
                any(RbacScope.class), any(RbacTarget.class));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(tenant), eq(institution), eq(audience)))
                .thenReturn(1);
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class)))
                .thenReturn(Map.of("templateCode", "PARENT_UPDATE", "channel", "IN_APP",
                        "subject", "", "body", "Hello {{child_name}} in {{class_name}}"));
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(Map.of(
                "recipient_user_id", recipient, "email", "parent@example.test", "mobile", "+910000000000",
                "child_name", "Aarav", "class_name", "Class 7 - A", "program_name", "", "semester_name", "")));
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), any(Object[].class))).thenReturn(false);

        Map<String,Object> result = service.dispatchGroup(tenant, principal,
                new CommunicationDispatchController.GroupDispatchRequest(institution, "PARENT",
                        "CLASS", audience, templateId, List.of("IN_APP", "SMS")));

        assertThat(result).containsEntry("status", "WAITING_PROVIDER").containsEntry("recipientsSaved", 1);
        ArgumentCaptor<String> query = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(query.capture(), any(Object[].class));
        assertThat(query.getValue()).contains("student_guardian_link", "gl.status='ACTIVE'",
                "gp.user_account_id", "sp.institution_id=?", "se.institution_id=sp.institution_id",
                "se.outcome='IN_PROGRESS'", "sec.class_id=?");
        verify(jdbc, times(2)).queryForObject(org.mockito.ArgumentMatchers.contains("communication_opt_out"),
                eq(Boolean.class), any(Object[].class));
        verify(jdbc, times(2)).update(org.mockito.ArgumentMatchers.contains("INSERT INTO app.message_dispatch"),
                any(Object[].class));
    }

    @Test
    void staffClassGroupTargetsActiveAssignmentsAndSubjectOrClassTeacherLinks() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        CampusOperationsService service = new CampusOperationsService(jdbc, permissions, mock(AuditLogService.class));
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID(), templateId = UUID.randomUUID(), audience = UUID.randomUUID();
        TenantPrincipal principal = new TenantPrincipal(tenant, sender, UserType.STAFF, "Coordinator", false);
        doNothing().when(permissions).authorize(any(RbacPrincipal.class), eq("MESSAGE_SEND"),
                any(RbacScope.class), any(RbacTarget.class));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(tenant), eq(institution), eq(audience)))
                .thenReturn(1);
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(Object[].class)))
                .thenReturn(Map.of("templateCode", "PARENT_UPDATE", "channel", "IN_APP",
                        "subject", "", "body", "Hello {{child_name}} in {{class_name}}"));
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(Map.of(
                "recipient_user_id", recipient, "email", "staff@example.test", "mobile", "+910000000000",
                "child_name", "", "class_name", "", "program_name", "", "semester_name", "")));
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), any(Object[].class))).thenReturn(false);

        Map<String,Object> result = service.dispatchGroup(tenant, principal,
                new CommunicationDispatchController.GroupDispatchRequest(institution, "STAFF",
                        "SECTION", audience, templateId, List.of("IN_APP")));

        assertThat(result).containsEntry("status", "WAITING_PROVIDER");
        ArgumentCaptor<String> query = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(query.capture(), any(Object[].class));
        assertThat(query.getValue()).contains("staff_assignment", "sa.status='ACTIVE'",
                "sa.effective_from<=current_date", "class_teacher_assignment",
                "subject_allocation", "sec.section_id=?");
    }
}
