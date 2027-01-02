package com.edu360.api.rbac;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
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
import com.edu360.api.identity.IdentityLinkStatus;
import com.edu360.api.identity.UserAccount;
import com.edu360.api.identity.UserAccountId;
import com.edu360.api.identity.UserAccountRepository;
import com.edu360.api.identity.UserAccountStatus;
import com.edu360.api.identity.UserIdentityLink;
import com.edu360.api.identity.UserIdentityLinkId;
import com.edu360.api.identity.UserIdentityLinkRepository;
import com.edu360.api.identity.UserType;
import com.edu360.api.identity.UsernameKind;
import com.edu360.api.rbac.dto.PasswordResetResponse;
import com.edu360.api.rbac.dto.PasswordScopeRequest;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantRepository;

/**
 * QA S8: password reset for the tenant-wide governance accounts (Management, Governing body approver,
 * Vice Chancellor, Data protection contact) shown on the Staff page's Governance tab. These accounts
 * have only TENANT-scope assignments, so the request carries no institutionId and the check runs at
 * RbacScope.tenant(). The real evaluator and the real guard are used; only the repositories are mocked
 * (H2 has no app.* tables).
 */
class TenantScopedPasswordResetTest {

    private static final String ACTION = "USER_PASSWORD_RESET_UNLOCK";
    private static final UUID TENANT_ID = UUID.randomUUID();
    private static final UUID ADMIN_ID = UUID.randomUUID();
    private static final UUID TARGET_ID = UUID.randomUUID();
    private static final UUID SYSTEM_ID = UUID.randomUUID();
    private static final UUID INSTITUTION_ID = UUID.randomUUID();
    private static final UUID ADMIN_ROLE_ID = UUID.randomUUID();
    private static final UUID GBA_ROLE_ID = UUID.randomUUID();
    private static final UUID MANAGEMENT_ROLE_ID = UUID.randomUUID();
    private static final UUID TEACHER_ROLE_ID = UUID.randomUUID();

    private ActionCatalogRepository actionCatalogRepository;
    private UserRoleAssignmentRepository assignments;
    private RoleActionRepository roleActions;
    private RoleDefinitionRepository roleDefinitions;
    private UserAccountRepository accounts;
    private UserIdentityLinkRepository links;
    private TenantRepository tenants;
    private KeycloakAdminClient keycloak;
    private Authentication auth;

    @BeforeEach
    void setUp() {
        actionCatalogRepository = mock(ActionCatalogRepository.class);
        assignments = mock(UserRoleAssignmentRepository.class);
        roleActions = mock(RoleActionRepository.class);
        roleDefinitions = mock(RoleDefinitionRepository.class);
        accounts = mock(UserAccountRepository.class);
        links = mock(UserIdentityLinkRepository.class);
        tenants = mock(TenantRepository.class);
        keycloak = mock(KeycloakAdminClient.class);
        auth = new UsernamePasswordAuthenticationToken(
                new TenantPrincipal(TENANT_ID, ADMIN_ID, UserType.STAFF, "School Admin", false),
                "n/a", Collections.emptyList());

        ActionCatalog action = new ActionCatalog();
        setField(action, "actionCode", ACTION);
        setField(action, "approvalAction", false);
        when(actionCatalogRepository.findById(ACTION)).thenReturn(Optional.of(action));
        when(roleActions.existsByIdTenantIdAndRoleDefinitionIdAndActionCode(TENANT_ID, ADMIN_ROLE_ID, ACTION)).thenReturn(true);

        role(ADMIN_ROLE_ID, "SCHOOL_ADMIN");
        role(GBA_ROLE_ID, "GOVERNING_BODY_APPROVER");
        role(MANAGEMENT_ROLE_ID, "MANAGEMENT");
        role(TEACHER_ROLE_ID, "TEACHER");
    }

    // ------------------------------------------------------------------ allowed

    @Test
    @DisplayName("The tenant owner admin resets a Governing body approver at TENANT scope and gets a temporary password")
    void tenantOwner_resetsGoverningBodyApprover() {
        callerHolds(tenantAssignment(ADMIN_ID, ADMIN_ROLE_ID));
        targetHolds(tenantAssignment(TARGET_ID, GBA_ROLE_ID));
        activeLinkFor(TARGET_ID);
        Tenant tenant = mock(Tenant.class);
        when(tenant.getKeycloakRealm()).thenReturn("abc");
        when(tenants.findById(TENANT_ID)).thenReturn(Optional.of(tenant));

        ResponseEntity<PasswordResetResponse> response =
                controller().resetPassword(TENANT_ID, TARGET_ID, new PasswordScopeRequest(null), auth);

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().temporaryPassword()).isNotBlank();
        verify(keycloak).resetPassword(eq("abc"), eq("kc-" + TARGET_ID), any(), eq(true));
    }

    @Test
    @DisplayName("T02 still lets the tenant owner (a top post) manage a Management account at TENANT scope")
    void tenantOwner_passesGuardForManagement() {
        callerHolds(tenantAssignment(ADMIN_ID, ADMIN_ROLE_ID));
        targetHolds(tenantAssignment(TARGET_ID, MANAGEMENT_ROLE_ID));

        assertThatCode(() -> guard().checkTenantScopedTargetAuthority(TENANT_ID, ADMIN_ID, TARGET_ID))
                .doesNotThrowAnyException();
    }

    // ------------------------------------------------------------------ refused

    @Test
    @DisplayName("An institution-scoped admin asking for a TENANT-scope reset is refused by the evaluator; Keycloak is untouched")
    void institutionAdmin_isRefusedAtTenantScope() {
        UserRoleAssignment institutionAdmin = assignment(ADMIN_ID, ADMIN_ROLE_ID, ScopeType.INSTITUTION, INSTITUTION_ID);
        when(assignments.findAllByIdTenantIdAndUserAccountIdAndStatusOrderByEffectiveFromAsc(
                TENANT_ID, ADMIN_ID, AssignmentStatus.ACTIVE)).thenReturn(List.of(institutionAdmin));
        when(assignments.findByIdTenantIdAndUserAccountIdAndScopeTypeAndInstitutionIdAndDepartmentIdAndStatus(
                TENANT_ID, ADMIN_ID, ScopeType.TENANT, null, null, AssignmentStatus.ACTIVE)).thenReturn(List.of());
        targetHolds(tenantAssignment(TARGET_ID, GBA_ROLE_ID));

        assertThatThrownBy(() -> controller().resetPassword(TENANT_ID, TARGET_ID, new PasswordScopeRequest(null), auth))
                .isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(keycloak);
    }

    @Test
    @DisplayName("A TENANT-scope reset of the SYSTEM account is refused")
    void systemTarget_isRefused() {
        callerHolds(tenantAssignment(ADMIN_ID, ADMIN_ROLE_ID));
        when(accounts.findById(new UserAccountId(TENANT_ID, SYSTEM_ID))).thenReturn(Optional.of(UserAccount.builder()
                .id(new UserAccountId(TENANT_ID, SYSTEM_ID)).userType(UserType.SYSTEM)
                .displayName("EDU 360 System").status(UserAccountStatus.ACTIVE).build()));

        assertThatThrownBy(() -> controller().resetPassword(TENANT_ID, SYSTEM_ID, new PasswordScopeRequest(null), auth))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage(UserGovernanceGuard.SYSTEM_ACCOUNT_MESSAGE);
        verifyNoInteractions(keycloak);
    }

    @Test
    @DisplayName("A TENANT-scope reset of the caller's own account is refused")
    void selfReset_isRefused() {
        callerHolds(tenantAssignment(ADMIN_ID, ADMIN_ROLE_ID));

        assertThatThrownBy(() -> controller().resetPassword(TENANT_ID, ADMIN_ID, new PasswordScopeRequest(null), auth))
                .isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(keycloak);
    }

    @Test
    @DisplayName("A TENANT-scope reset of an institution member is refused (T01 still applies through the institution form)")
    void institutionMemberTarget_isRefusedAtTenantScope() {
        callerHolds(tenantAssignment(ADMIN_ID, ADMIN_ROLE_ID));
        targetHolds(assignment(TARGET_ID, TEACHER_ROLE_ID, ScopeType.INSTITUTION, INSTITUTION_ID));

        assertThatThrownBy(() -> controller().resetPassword(TENANT_ID, TARGET_ID, new PasswordScopeRequest(null), auth))
                .isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(keycloak);
    }

    @Test
    @DisplayName("T02 is not loosened: a non-top caller is refused for a Management target at TENANT scope")
    void lowerCaller_isRefusedForManagementTarget() {
        UUID lowerCaller = UUID.randomUUID();
        when(assignments.findByIdTenantIdAndUserAccountIdAndStatus(TENANT_ID, lowerCaller, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(assignment(lowerCaller, TEACHER_ROLE_ID, ScopeType.TENANT, null)));
        targetHolds(tenantAssignment(TARGET_ID, MANAGEMENT_ROLE_ID));

        assertThatThrownBy(() -> guard().checkTenantScopedTargetAuthority(TENANT_ID, lowerCaller, TARGET_ID))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("governance authority");
    }

    @Test
    @DisplayName("The institution-scoped form is unchanged: it still runs T01 and refuses a tenant-only target")
    void institutionForm_stillRunsT01() {
        targetHolds(tenantAssignment(TARGET_ID, GBA_ROLE_ID));

        assertThatThrownBy(() -> guard().checkTargetUserAuthority(TENANT_ID, ADMIN_ID, TARGET_ID, INSTITUTION_ID))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("institution scope");
    }

    // ------------------------------------------------------------------ helpers

    private UserPasswordResetUnlockController controller() {
        PermissionEvaluatorService evaluator =
                new PermissionEvaluatorService(actionCatalogRepository, assignments, roleActions);
        return new UserPasswordResetUnlockController(evaluator, tenants, links, keycloak,
                mock(AuditLogService.class), guard());
    }

    private UserGovernanceGuard guard() {
        return new UserGovernanceGuard(assignments, roleDefinitions, accounts);
    }

    private void callerHolds(UserRoleAssignment a) {
        when(assignments.findByIdTenantIdAndUserAccountIdAndScopeTypeAndInstitutionIdAndDepartmentIdAndStatus(
                TENANT_ID, ADMIN_ID, ScopeType.TENANT, null, null, AssignmentStatus.ACTIVE)).thenReturn(List.of(a));
        when(assignments.findAllByIdTenantIdAndUserAccountIdAndStatusOrderByEffectiveFromAsc(
                TENANT_ID, ADMIN_ID, AssignmentStatus.ACTIVE)).thenReturn(List.of(a));
        when(assignments.findByIdTenantIdAndUserAccountIdAndStatus(TENANT_ID, ADMIN_ID, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(a));
    }

    private void targetHolds(UserRoleAssignment a) {
        when(assignments.findByIdTenantIdAndUserAccountIdAndStatus(TENANT_ID, TARGET_ID, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(a));
    }

    private void activeLinkFor(UUID userId) {
        when(links.findFirstByIdTenantIdAndUserAccountIdAndStatus(TENANT_ID, userId, IdentityLinkStatus.ACTIVE))
                .thenReturn(Optional.of(UserIdentityLink.builder()
                        .id(new UserIdentityLinkId(TENANT_ID, UUID.randomUUID()))
                        .userAccountId(userId)
                        .identityRealm("abc")
                        .identitySubject("kc-" + userId)
                        .usernameKind(UsernameKind.EMAIL)
                        .status(IdentityLinkStatus.ACTIVE)
                        .build()));
    }

    private void role(UUID id, String code) {
        when(roleDefinitions.findById(new RoleDefinitionId(TENANT_ID, id))).thenReturn(Optional.of(RoleDefinition.builder()
                .id(new RoleDefinitionId(TENANT_ID, id)).roleCode(code).roleName(code).build()));
    }

    private static UserRoleAssignment tenantAssignment(UUID userId, UUID roleId) {
        return assignment(userId, roleId, ScopeType.TENANT, null);
    }

    private static UserRoleAssignment assignment(UUID userId, UUID roleId, ScopeType scope, UUID institutionId) {
        return UserRoleAssignment.builder()
                .id(new UserRoleAssignmentId(TENANT_ID, UUID.randomUUID()))
                .userAccountId(userId)
                .roleDefinitionId(roleId)
                .scopeType(scope)
                .institutionId(institutionId)
                .effectiveFrom(Instant.now().minusSeconds(3600))
                .status(AssignmentStatus.ACTIVE)
                .build();
    }

    private static void setField(Object target, String fieldName, Object value) {
        try {
            var field = target.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }
}
