package com.edu360.api.rbac;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.config.keycloak.KeycloakAdminClient;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserAccount;
import com.edu360.api.identity.UserAccountId;
import com.edu360.api.identity.UserAccountRepository;
import com.edu360.api.identity.UserAccountService;
import com.edu360.api.identity.UserAccountStatus;
import com.edu360.api.identity.UserIdentityLinkRepository;
import com.edu360.api.identity.UserType;
import com.edu360.api.platform.PlanRepository;
import com.edu360.api.rbac.dto.AssignRoleRequest;
import com.edu360.api.rbac.dto.CreateUserRequest;
import com.edu360.api.rbac.dto.InstitutionScopeRequest;
import com.edu360.api.rbac.dto.PasswordScopeRequest;
import com.edu360.api.rbac.dto.UpdateUserRequest;
import com.edu360.api.rbac.dto.UserListResponse;
import com.edu360.api.rbac.dto.UserSummaryResponse;
import com.edu360.api.tenant.TenantRepository;

/**
 * BUG 3: the reserved per-tenant SYSTEM job actor ("EDU 360 System", created by
 * TenantSystemActorProvisioner) is hidden from tenant user management and cannot be changed by a
 * tenant admin. Listing leaves it out, reading or changing it is 403, creating a SYSTEM account is
 * 400, and it never counts against the user limit.
 */
class SystemAccountProtectionTest {

    private static final UUID TENANT_ID = UUID.randomUUID();
    private static final UUID ADMIN_ID = UUID.randomUUID();
    private static final UUID SYSTEM_ID = UUID.randomUUID();
    private static final UUID STAFF_ID = UUID.randomUUID();
    private static final UUID INSTITUTION_ID = UUID.randomUUID();

    private UserAccountRepository userAccountRepository;
    private PermissionEvaluatorService permissionEvaluatorService;
    private Authentication auth;

    @BeforeEach
    void setUp() {
        userAccountRepository = mock(UserAccountRepository.class);
        permissionEvaluatorService = mock(PermissionEvaluatorService.class);
        auth = new UsernamePasswordAuthenticationToken(
                new TenantPrincipal(TENANT_ID, ADMIN_ID, UserType.STAFF, "School Admin", false),
                "n/a", Collections.emptyList());
        when(userAccountRepository.findById(new UserAccountId(TENANT_ID, SYSTEM_ID)))
                .thenReturn(Optional.of(account(SYSTEM_ID, UserType.SYSTEM, "EDU 360 System")));
    }

    private static UserAccount account(UUID id, UserType type, String name) {
        return UserAccount.builder()
                .id(new UserAccountId(TENANT_ID, id))
                .userType(type)
                .displayName(name)
                .status(UserAccountStatus.ACTIVE)
                .build();
    }

    private UserGovernanceGuard realGuard() {
        return new UserGovernanceGuard(mock(UserRoleAssignmentRepository.class),
                mock(RoleDefinitionRepository.class), userAccountRepository);
    }

    // ---- list / detail ----

    @Test
    @DisplayName("Tenant-scope list asks the repository for every account except SYSTEM")
    void list_tenantScope_excludesSystem() {
        UserViewController controller = new UserViewController(permissionEvaluatorService, userAccountRepository);
        when(userAccountRepository.findByIdTenantIdAndUserTypeNot(TENANT_ID, UserType.SYSTEM))
                .thenReturn(List.of(account(STAFF_ID, UserType.STAFF, "Anita")));

        ResponseEntity<UserListResponse> response = controller.listUsers(TENANT_ID, ScopeType.TENANT, null, null, auth);

        assertThat(response.getBody().users()).extracting(UserSummaryResponse::userType).containsExactly(UserType.STAFF);
        verify(userAccountRepository).findByIdTenantIdAndUserTypeNot(TENANT_ID, UserType.SYSTEM);
        verify(userAccountRepository, never()).findByIdTenantId(any());
    }

    @Test
    @DisplayName("Institution-scope list drops a SYSTEM row even if the query returned one")
    void list_institutionScope_dropsSystem() {
        UserViewController controller = new UserViewController(permissionEvaluatorService, userAccountRepository);
        when(userAccountRepository.findByTenantIdAndInstitutionIdAndAssignmentStatus(TENANT_ID, INSTITUTION_ID, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(account(STAFF_ID, UserType.STAFF, "Anita"),
                        account(SYSTEM_ID, UserType.SYSTEM, "EDU 360 System")));

        ResponseEntity<UserListResponse> response =
                controller.listUsers(TENANT_ID, ScopeType.INSTITUTION, INSTITUTION_ID, null, auth);

        assertThat(response.getBody().users()).extracting(UserSummaryResponse::displayName).containsExactly("Anita");
    }

    @Test
    @DisplayName("Reading the SYSTEM account directly is 403")
    void detail_system_isForbidden() {
        UserViewController controller = new UserViewController(permissionEvaluatorService, userAccountRepository);

        assertThatThrownBy(() -> controller.getUser(TENANT_ID, SYSTEM_ID, ScopeType.TENANT, null, null, auth))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage(UserGovernanceGuard.SYSTEM_ACCOUNT_MESSAGE);
    }

    // ---- mutations ----

    @Test
    @DisplayName("Deactivating the SYSTEM account is 403 and nothing is saved")
    void deactivate_system_isForbidden() {
        KeycloakAdminClient keycloak = mock(KeycloakAdminClient.class);
        UserDeactivationController controller = new UserDeactivationController(
                permissionEvaluatorService, userAccountRepository, mock(UserRoleAssignmentRepository.class),
                mock(UserIdentityLinkRepository.class), mock(TenantRepository.class), keycloak,
                mock(AuditLogService.class));

        assertThatThrownBy(() -> controller.deactivateUser(
                TENANT_ID, SYSTEM_ID, new InstitutionScopeRequest(INSTITUTION_ID), auth))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage(UserGovernanceGuard.SYSTEM_ACCOUNT_MESSAGE);
        verify(userAccountRepository, never()).save(any());
        verifyNoInteractions(keycloak);
    }

    @Test
    @DisplayName("Editing (renaming) the SYSTEM account is 403 and nothing is saved")
    void edit_system_isForbidden() {
        UserEditController controller = new UserEditController(permissionEvaluatorService, userAccountRepository);

        assertThatThrownBy(() -> controller.updateUser(TENANT_ID, SYSTEM_ID,
                new UpdateUserRequest(ScopeType.INSTITUTION, INSTITUTION_ID, null, "Renamed", null, null), auth))
                .isInstanceOf(UnauthorizedException.class);
        verify(userAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("The governance guard refuses a SYSTEM target (password reset, unlock, MFA reset, temp password)")
    void guard_systemTarget_isForbidden() {
        assertThatThrownBy(() -> realGuard().checkTargetUserAuthority(TENANT_ID, ADMIN_ID, SYSTEM_ID, INSTITUTION_ID))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage(UserGovernanceGuard.SYSTEM_ACCOUNT_MESSAGE);
    }

    @Test
    @DisplayName("Password reset on the SYSTEM account is 403 before Keycloak is touched")
    void passwordReset_system_isForbidden() {
        KeycloakAdminClient keycloak = mock(KeycloakAdminClient.class);
        UserPasswordResetUnlockController controller = new UserPasswordResetUnlockController(
                permissionEvaluatorService, mock(TenantRepository.class), mock(UserIdentityLinkRepository.class),
                keycloak, mock(AuditLogService.class), realGuard());

        assertThatThrownBy(() -> controller.resetPassword(TENANT_ID, SYSTEM_ID, new PasswordScopeRequest(INSTITUTION_ID), auth))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> controller.unlockUser(TENANT_ID, SYSTEM_ID, new PasswordScopeRequest(INSTITUTION_ID), auth))
                .isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(keycloak);
    }

    private RoleAssignmentService roleAssignmentService(UserRoleAssignmentRepository assignments, KeycloakAdminClient keycloak) {
        when(permissionEvaluatorService.can(any(), eq("ROLE_ASSIGN"), any(), any())).thenReturn(PermissionDecision.allow());
        return new RoleAssignmentService(assignments, mock(RoleDefinitionRepository.class), mock(RoleActionRepository.class),
                mock(StandardRoleRepository.class), mock(StandardRoleActionRepository.class), userAccountRepository,
                mock(UserIdentityLinkRepository.class), permissionEvaluatorService, keycloak, mock(AuditLogService.class));
    }

    @Test
    @DisplayName("Assigning a role to the SYSTEM account is 403")
    void assignRole_system_isForbidden() {
        UserRoleAssignmentRepository assignments = mock(UserRoleAssignmentRepository.class);
        RoleAssignmentService service = roleAssignmentService(assignments, mock(KeycloakAdminClient.class));

        assertThatThrownBy(() -> service.assignRole(new RbacPrincipal(TENANT_ID, ADMIN_ID), SYSTEM_ID,
                new AssignRoleRequest(UUID.randomUUID(), null, ScopeType.INSTITUTION, INSTITUTION_ID, null, null, null)))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage(UserGovernanceGuard.SYSTEM_ACCOUNT_MESSAGE);
        verify(assignments, never()).save(any());
    }

    @Test
    @DisplayName("Ending a role assignment held by the SYSTEM account is 403")
    void endRoleAssignment_system_isForbidden() {
        UserRoleAssignmentRepository assignments = mock(UserRoleAssignmentRepository.class);
        UUID assignmentId = UUID.randomUUID();
        when(assignments.findByIdTenantIdAndIdUserRoleAssignmentId(TENANT_ID, assignmentId))
                .thenReturn(Optional.of(UserRoleAssignment.builder()
                        .id(new UserRoleAssignmentId(TENANT_ID, assignmentId))
                        .userAccountId(SYSTEM_ID)
                        .roleDefinitionId(UUID.randomUUID())
                        .scopeType(ScopeType.INSTITUTION)
                        .institutionId(INSTITUTION_ID)
                        .status(AssignmentStatus.ACTIVE)
                        .build()));
        RoleAssignmentService service = roleAssignmentService(assignments, mock(KeycloakAdminClient.class));

        assertThatThrownBy(() -> service.endRoleAssignment(new RbacPrincipal(TENANT_ID, ADMIN_ID), assignmentId))
                .isInstanceOf(UnauthorizedException.class);
        verify(assignments, never()).save(any());
    }

    // ---- creation and user limit ----

    private UserAccountService userAccountService(TenantRepository tenants) {
        return new UserAccountService(userAccountRepository, mock(UserIdentityLinkRepository.class), tenants,
                mock(PlanRepository.class), permissionEvaluatorService, mock(KeycloakAdminClient.class),
                mock(RoleAssignmentService.class), mock(AuditLogService.class));
    }

    @Test
    @DisplayName("Creating a SYSTEM account through user management is 400 and nothing is saved")
    void createUser_system_isRejected() {
        UserAccountService service = userAccountService(mock(TenantRepository.class));
        CreateUserRequest request = new CreateUserRequest(UserType.SYSTEM, "Another System", "sys@example.com",
                null, null, "TEACHER", ScopeType.INSTITUTION, INSTITUTION_ID, null);

        assertThatThrownBy(() -> service.createUser(new RbacPrincipal(TENANT_ID, ADMIN_ID), request))
                .isInstanceOf(IllegalArgumentException.class);
        verify(userAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("The user-limit count leaves out SYSTEM (banner, create-user limit, dashboard)")
    void userLimit_excludesSystem() {
        TenantRepository tenants = mock(TenantRepository.class);
        when(tenants.findById(TENANT_ID)).thenReturn(Optional.empty());
        when(userAccountRepository.countByIdTenantIdAndStatusNotAndUserTypeNot(
                TENANT_ID, UserAccountStatus.DEACTIVATED, UserType.SYSTEM)).thenReturn(7L);

        UserAccountService.UserLimit limit = userAccountService(tenants).currentUserLimit(TENANT_ID);

        assertThat(limit.active()).isEqualTo(7L);
        verify(userAccountRepository).countByIdTenantIdAndStatusNotAndUserTypeNot(
                TENANT_ID, UserAccountStatus.DEACTIVATED, UserType.SYSTEM);
    }

    @Test
    @DisplayName("An ordinary target passes the SYSTEM check")
    void guard_ordinaryTarget_passes() {
        when(userAccountRepository.findById(new UserAccountId(TENANT_ID, STAFF_ID)))
                .thenReturn(Optional.of(account(STAFF_ID, UserType.STAFF, "Anita")));
        realGuard().assertNotSystemAccount(TENANT_ID, STAFF_ID);
        verify(userAccountRepository).findById(new UserAccountId(TENANT_ID, STAFF_ID));
    }
}
