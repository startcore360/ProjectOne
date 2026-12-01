package com.edu360.api.campusops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

class GroupDispatchOptOutTest {
    @Test
    void parentGroupResolvesActiveInstitutionLinkedChildAndSkipsOptedOutChannel() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        CampusOperationsService service = new CampusOperationsService(jdbc,
                mock(PermissionEvaluatorService.class), mock(AuditLogService.class));
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), sender = UUID.randomUUID();
        UUID parent = UUID.randomUUID(), audience = UUID.randomUUID(), templateId = UUID.randomUUID();
        TenantPrincipal principal = new TenantPrincipal(tenant, sender, UserType.STAFF, "Staff", false);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(tenant), eq(institution), eq(audience)))
                .thenReturn(1);
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq(tenant), eq(institution), eq(templateId)))
                .thenReturn(Map.of("templateCode", "PARENT_UPDATE", "channel", "EMAIL",
                        "subject", "", "body", "Hello {{child_name}} from {{class_name}}"));
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(Map.of(
                "recipient_user_id", parent, "email", "parent@example.test", "mobile", "",
                "child_name", "Asha", "class_name", "Year 7 · A", "program_name", "", "semester_name", "")));
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq(tenant), eq(institution), eq(parent), anyString()))
                .thenAnswer(invocation -> "SMS".equals(invocation.getArgument(5)));

        var result = service.dispatchGroup(tenant, principal,
                new CommunicationDispatchController.GroupDispatchRequest(institution, "PARENT",
                        "CLASS", audience, templateId, List.of("SMS", "EMAIL")));

        assertThat(result.get("status")).isEqualTo("WAITING_PROVIDER");
        assertThat(result.get("recipientsSaved")).isEqualTo(1);
        assertThat(result.get("recipientsQueued")).isEqualTo(0);
        org.mockito.ArgumentCaptor<String> recipientSql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(recipientSql.capture(), any(Object[].class));
        assertThat(recipientSql.getValue()).contains("student_guardian_link", "gl.status='ACTIVE'",
                "gp.user_account_id=?", "sp.institution_id=?", "se.institution_id=sp.institution_id");
        verify(jdbc).queryForObject(anyString(), eq(Boolean.class), eq(tenant), eq(institution), eq(parent), eq("SMS"));
        verify(jdbc).queryForObject(anyString(), eq(Boolean.class), eq(tenant), eq(institution), eq(parent), eq("EMAIL"));
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("INSERT INTO app.message_dispatch"),
                org.mockito.ArgumentMatchers.<Object[]>argThat(args ->
                        args.length > 10 && "EMAIL".equals(args[4])
                                && "Hello Asha from Year 7 · A".equals(args[9])
                                && "PARENT_GROUP".equals(args[13])));
    }

    @Test
    void allOptedOutParentGroupDoesNotCreateDispatchRows() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        CampusOperationsService service = new CampusOperationsService(jdbc,
                mock(PermissionEvaluatorService.class), mock(AuditLogService.class));
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), sender = UUID.randomUUID();
        UUID parent = UUID.randomUUID(), audience = UUID.randomUUID(), templateId = UUID.randomUUID();
        TenantPrincipal principal = new TenantPrincipal(tenant, sender, UserType.STAFF, "Staff", false);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(tenant), eq(institution), eq(audience)))
                .thenReturn(1);
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq(tenant), eq(institution), eq(templateId)))
                .thenReturn(Map.of("templateCode", "PARENT_UPDATE", "channel", "EMAIL",
                        "subject", "", "body", "Hello {{child_name}}"));
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(Map.of(
                "recipient_user_id", parent, "email", "parent@example.test", "mobile", "",
                "child_name", "Asha", "class_name", "Year 7", "program_name", "", "semester_name", "")));
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq(tenant), eq(institution), eq(parent), anyString()))
                .thenReturn(true);

        assertThatThrownBy(() -> service.dispatchGroup(tenant, principal,
                new CommunicationDispatchController.GroupDispatchRequest(institution, "PARENT",
                        "CLASS", audience, templateId, List.of("SMS", "EMAIL"))))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("opted out");
        verify(jdbc, never()).update(org.mockito.ArgumentMatchers.contains("INSERT INTO app.message_dispatch"),
                org.mockito.ArgumentMatchers.<Object[]>any());
    }
}
