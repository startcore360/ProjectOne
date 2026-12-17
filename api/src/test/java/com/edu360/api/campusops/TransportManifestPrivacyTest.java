package com.edu360.api.campusops;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

class TransportManifestPrivacyTest {
    @Test
    void routeViewerDoesNotReceiveVerifiedParentPhone() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        CampusOperationsService service = new CampusOperationsService(jdbc, permissions, mock(AuditLogService.class));
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), user = UUID.randomUUID();
        when(permissions.can(any(), eq("DRIVER_ROUTE_VIEW"), any(), any()))
                .thenReturn(PermissionDecision.allow());
        when(permissions.can(any(), eq("TRANSPORT_MANAGE"), any(), any()))
                .thenReturn(PermissionDecision.deny("NOT_ALLOWED", "Not permitted."));
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        service.transportManifest(tenant,
                new TenantPrincipal(tenant, user, UserType.STAFF, "Route viewer", false),
                institution, UUID.randomUUID());

        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(sql.capture(), args.capture());
        org.assertj.core.api.Assertions.assertThat(args.getValue()[0]).isEqualTo(false);
        org.assertj.core.api.Assertions.assertThat(sql.getValue()).contains("gp.mobile_verified_at IS NOT NULL");
    }

    @Test
    void transportManagerMayReceiveVerifiedParentPhoneForDriverManifest() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        CampusOperationsService service = new CampusOperationsService(jdbc, permissions, mock(AuditLogService.class));
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), user = UUID.randomUUID();
        when(permissions.can(any(), eq("DRIVER_ROUTE_VIEW"), any(), any()))
                .thenReturn(PermissionDecision.deny("NOT_ALLOWED", "Not permitted."));
        when(permissions.can(any(), eq("TRANSPORT_MANAGE"), any(), any()))
                .thenReturn(PermissionDecision.allow());
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        service.transportManifest(tenant,
                new TenantPrincipal(tenant, user, UserType.STAFF, "Transport manager", false),
                institution, UUID.randomUUID());

        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(sql.capture(), args.capture());
        org.assertj.core.api.Assertions.assertThat(args.getValue()[0]).isEqualTo(true);
        org.assertj.core.api.Assertions.assertThat(sql.getValue()).contains("gp.mobile_verified_at IS NOT NULL");
    }
}
