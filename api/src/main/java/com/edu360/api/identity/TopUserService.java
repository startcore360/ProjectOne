package com.edu360.api.identity;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.keycloak.KeycloakAdminClient;
import com.edu360.api.config.keycloak.KeycloakProvisioningException;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.dto.TopUserCreateRequest;
import com.edu360.api.identity.dto.TopUserResponse;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.RoleAssignmentService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.dto.AssignRoleRequest;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantRepository;

import lombok.RequiredArgsConstructor;

/**
 * Service managing top governance account creation (Story #23 / Action #268: TENANT_TOP_USERS_CREATE):
 * - Enforces Rule F-12 & C6: Two-step login requirement on all top governance accounts.
 * - Enforces Decision C9: MANAGEMENT and GOVERNING_BODY_APPROVER mapped to UserType.GOVERNANCE,
 *   VICE_CHANCELLOR and DATA_PROTECTION_CONTACT mapped to UserType.STAFF.
 * - Enforces Addendum Rule 11: Prohibition of self-assignment / self-elevation.
 */
@Service
@RequiredArgsConstructor
public class TopUserService {

    private static final Logger log = LoggerFactory.getLogger(TopUserService.class);

    private static final Set<String> ALLOWED_TOP_ROLES = Set.of(
            "MANAGEMENT",
            "DATA_PROTECTION_CONTACT",
            "VICE_CHANCELLOR",
            "GOVERNING_BODY_APPROVER"
    );

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.edu360.api.auth.TemporaryPasswordVault temporaryPasswordVault;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final UserAccountRepository userAccountRepository;
    private final UserIdentityLinkRepository userIdentityLinkRepository;
    private final TenantRepository tenantRepository;
    private final PermissionEvaluatorService permissionEvaluatorService;
    private final KeycloakAdminClient keycloakAdminClient;
    private final RoleAssignmentService roleAssignmentService;
    private final AuditLogService auditLogService;

    /** One governance / top user as shown in the Governance tab of the Staff screen. */
    public record TopUserListItem(UUID userAccountId, String displayName, String email, String mobile,
            String roleCode, String roleName, UserAccountStatus status) {}

    /**
     * The people holding a top governance role (Management, Data Protection Contact, Vice Chancellor,
     * Governing Body Approver) in this tenant. They have a sign-in account and a role but no staff record,
     * so the Staff directory cannot show them. Same permission as creating them.
     */
    @Transactional(readOnly = true)
    public java.util.List<TopUserListItem> listTopUsers(RbacPrincipal principal, UUID tenantId) {
        Objects.requireNonNull(principal, "principal is required");
        if (!principal.tenantId().equals(tenantId)) {
            throw new ResourceNotFoundException("Tenant not found or does not match authenticated context");
        }
        permissionEvaluatorService.authorize(principal, "TENANT_TOP_USERS_CREATE", RbacScope.tenant(), RbacTarget.NONE);
        if (jdbc == null) return java.util.List.of();
        return jdbc.query("""
                SELECT ua.user_account_id, ua.display_name, ua.email, ua.mobile, ua.status,
                       COALESCE(rd.base_standard_role, rd.role_code) AS role_code, rd.role_name
                  FROM app.user_role_assignment ura
                  JOIN app.role_definition rd
                    ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
                  JOIN app.user_account ua
                    ON ua.tenant_id=ura.tenant_id AND ua.user_account_id=ura.user_account_id
                 WHERE ura.tenant_id=? AND ura.scope_type='TENANT'
                   AND COALESCE(rd.base_standard_role, rd.role_code) IN
                       ('MANAGEMENT','DATA_PROTECTION_CONTACT','VICE_CHANCELLOR','GOVERNING_BODY_APPROVER')
                   AND ((ura.status='ACTIVE' AND ura.effective_from<=now()
                         AND (ura.effective_to IS NULL OR ura.effective_to>now()))
                     -- TPA-24: a deactivated member stays on the list with the role they held until that moment
                     OR (ua.status='DEACTIVATED' AND ura.status='ENDED' AND ura.effective_to>=ua.deactivated_at))
                 ORDER BY ua.display_name, ua.user_account_id
                """, (rs, row) -> new TopUserListItem(
                        rs.getObject("user_account_id", UUID.class), rs.getString("display_name"),
                        rs.getString("email"), rs.getString("mobile"), rs.getString("role_code"),
                        rs.getString("role_name"), UserAccountStatus.valueOf(rs.getString("status"))),
                tenantId);
    }

    @Transactional
    public TopUserResponse createTopUser(RbacPrincipal principal, UUID tenantId, TopUserCreateRequest request) {
        Objects.requireNonNull(principal, "principal is required");
        Objects.requireNonNull(tenantId, "tenantId is required");
        Objects.requireNonNull(request, "request is required");

        if (!principal.tenantId().equals(tenantId)) {
            throw new ResourceNotFoundException("Tenant not found or does not match authenticated context");
        }

        // 1. Authorize action TENANT_TOP_USERS_CREATE in TENANT scope
        permissionEvaluatorService.authorize(
                principal,
                "TENANT_TOP_USERS_CREATE",
                RbacScope.tenant(),
                RbacTarget.NONE
        );

        // 2. Validate role code
        String roleCode = request.roleCode() != null ? request.roleCode().trim().toUpperCase() : "";
        if (!ALLOWED_TOP_ROLES.contains(roleCode)) {
            throw new BusinessRuleViolationException(
                    "INVALID_TOP_ROLE",
                    "Role code '" + roleCode + "' is not an allowed top governance role. Allowed: " + ALLOWED_TOP_ROLES
            );
        }

        // A school has a Principal (the School Principal role), not a Vice Chancellor. A Vice Chancellor is a
        // university-level role: it shows the university menu and has none of the school's approval rights.
        if ("VICE_CHANCELLOR".equals(roleCode) && tenantRepository.findById(tenantId)
                .map(t -> "STANDALONE_SCHOOL".equals(t.getTenantType())).orElse(false)) {
            throw new BusinessRuleViolationException(
                    "VICE_CHANCELLOR_NOT_FOR_SCHOOL",
                    "A school does not have a Vice Chancellor. Give this person the School Principal role under Users & roles instead."
            );
        }

        // 3. Addendum Rule 11 / Separation of Duty: Cannot assign to self
        String normalizedEmail = request.email().toLowerCase().trim();
        UserAccount callerAccount = userAccountRepository.findById(new UserAccountId(tenantId, principal.userAccountId()))
                .orElse(null);

        if (callerAccount != null && callerAccount.getEmail() != null
                && callerAccount.getEmail().equalsIgnoreCase(normalizedEmail)) {
            log.warn("Security check: user {} attempted to assign top governance role {} to themselves [Addendum rule 11]",
                    principal.userAccountId(), roleCode);
            throw new UnauthorizedException(
                    "A principal may not assign or create a top governance role for their own account (Addendum rule 11 / separation of duty)."
            );
        }

        // 4. Check email uniqueness in tenant
        if (userAccountRepository.existsByIdTenantIdAndEmail(tenantId, normalizedEmail)) {
            throw new DuplicateResourceException(
                    "A user with email '" + normalizedEmail + "' already exists in this tenant.",
                    "email"
            );
        }

        // 5. Decision C9: UserType classification
        UserType userType = ("MANAGEMENT".equals(roleCode) || "GOVERNING_BODY_APPROVER".equals(roleCode))
                ? UserType.GOVERNANCE
                : UserType.STAFF;

        // 6. Resolve Keycloak Realm
        Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
        String realm = tenant != null && tenant.getKeycloakRealm() != null
                ? tenant.getKeycloakRealm()
                : tenantId.toString() + "-realm";

        // 7. Generate temporary password
        String tempPassword = generateTemporaryPassword();

        // 8. Provision user in Keycloak tenant realm (mustChangePassword = true, two-step login required)
        String keycloakUserId = keycloakAdminClient.provisionUser(
                realm,
                request.displayName().trim(),
                normalizedEmail,
                tempPassword,
                true
        );
        if (keycloakUserId == null || keycloakUserId.isBlank()) {
            throw new KeycloakProvisioningException("Keycloak did not return a valid user id for top user");
        }
        // If anything below fails the database rolls back; remove the sign-in identity too, so a retry
        // with the same email is not refused as "already exists" by Keycloak.
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            final String createdKeycloakUserId = keycloakUserId;
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != TransactionSynchronization.STATUS_COMMITTED) {
                        try {
                            keycloakAdminClient.deleteUser(realm, createdKeycloakUserId);
                        } catch (RuntimeException cleanupFailure) {
                            log.error("Could not remove orphan top-user identity {} from realm {} after rollback",
                                    createdKeycloakUserId, realm, cleanupFailure);
                        }
                    }
                }
            });
        }
        log.info("Provisioned Keycloak account {} for top user '{}' ({}) in realm '{}'",
                keycloakUserId, request.displayName(), normalizedEmail, realm);

        // 9. Persist UserAccount (app.user_account)
        UUID userAccountId = UUID.randomUUID();
        UserAccount account = UserAccount.builder()
                .id(new UserAccountId(tenantId, userAccountId))
                .userType(userType)
                .displayName(request.displayName().trim())
                .email(normalizedEmail)
                .mobile(request.mobile() != null && !request.mobile().isBlank() ? request.mobile().trim() : null)
                .status(UserAccountStatus.PENDING_ACTIVATION)
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build();

        // Flush now: the password vault writes with plain SQL and has a foreign key to this row.
        UserAccount savedAccount = userAccountRepository.saveAndFlush(account);
        if (temporaryPasswordVault != null) {
            temporaryPasswordVault.store(tenantId, savedAccount.getId().getUserAccountId(), principal.userAccountId(), tempPassword);
        }

        // 10. Persist UserIdentityLink (app.user_identity_link)
        UserIdentityLink identityLink = UserIdentityLink.builder()
                .id(new UserIdentityLinkId(tenantId, UUID.randomUUID()))
                .userAccountId(userAccountId)
                .identityRealm(realm)
                .identitySubject(keycloakUserId)
                .usernameKind(UsernameKind.EMAIL)
                .status(IdentityLinkStatus.ACTIVE)
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build();

        userIdentityLinkRepository.save(identityLink);

        // 11. Assign top governance role in TENANT scope
        AssignRoleRequest assignReq = new AssignRoleRequest(
                null,
                roleCode,
                ScopeType.TENANT,
                null,
                null,
                null,
                null
        );
        roleAssignmentService.assignRole(principal, userAccountId, assignReq);

        // 12. Audit log [Rule F-12]
        auditLogService.record(
                AuditEventType.TOP_USER_CREATED,
                null,
                principal.userAccountId().toString(),
                null,
                String.format("Created top governance user '%s' (%s) with role %s [Rule F-12, C6, C9]",
                        request.displayName(), normalizedEmail, roleCode)
        );

        log.info("Successfully created top governance user {} ({}) with role {} in tenant {}",
                userAccountId, normalizedEmail, roleCode, tenantId);

        return new TopUserResponse(
                userAccountId,
                savedAccount.getDisplayName(),
                savedAccount.getEmail(),
                savedAccount.getMobile(),
                roleCode,
                userType,
                savedAccount.getStatus(),
                tempPassword,
                true,
                "Top governance user created with two-step login requirement [Rule F-12, C6, C9]."
        );
    }

    private String generateTemporaryPassword() {
        return com.edu360.api.auth.TemporaryPasswordGenerator.generate();
    }
}
