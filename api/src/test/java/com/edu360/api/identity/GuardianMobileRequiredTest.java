package com.edu360.api.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.keycloak.KeycloakAdminClient;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.platform.PlanRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RoleAssignmentService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.dto.CreateUserRequest;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantRepository;

/**
 * A mobile is optional for new accounts, except a parent or guardian account: guardians are matched by
 * their mobile. The create-user form applies the same rule, so both sides say the same thing.
 */
class GuardianMobileRequiredTest {

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void guardianWithoutMobileIsRefusedOnTheMobileField(String mobile) {
        UserAccountRepository accounts = mock(UserAccountRepository.class);
        TenantRepository tenants = mock(TenantRepository.class);
        KeycloakAdminClient keycloak = mock(KeycloakAdminClient.class);
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = mock(Tenant.class);
        when(tenant.getKeycloakRealm()).thenReturn("tenant-realm");
        when(tenant.getPlanId()).thenReturn(null);
        when(tenants.findById(tenantId)).thenReturn(Optional.of(tenant));

        UserAccountService service = new UserAccountService(accounts, mock(UserIdentityLinkRepository.class), tenants,
                mock(PlanRepository.class), mock(PermissionEvaluatorService.class), keycloak,
                mock(RoleAssignmentService.class), mock(AuditLogService.class));
        CreateUserRequest request = new CreateUserRequest(UserType.GUARDIAN, "Ravi Kumar", "ravi@example.com",
                mobile, null, null, ScopeType.TENANT, null, null);

        assertThatThrownBy(() -> service.createUser(new RbacPrincipal(tenantId, UUID.randomUUID()), request))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class, ex -> {
                    assertThat(ex.getFieldName()).isEqualTo("mobile");
                    assertThat(ex.getMessage()).isEqualTo("Enter the guardian's mobile number.");
                });
        verify(keycloak, never()).provisionUser(anyString(), anyString(), any(), anyString(), anyBoolean());
    }
}
