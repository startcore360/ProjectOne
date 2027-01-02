package com.edu360.api.identity;

import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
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
import com.edu360.api.platform.PlanRepository;
import com.edu360.api.notifications.email.NotificationEmailPort;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.RoleAssignmentService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.dto.AssignRoleRequest;
import com.edu360.api.rbac.dto.CreateUserRequest;
import com.edu360.api.rbac.dto.CreateUserResponse;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantRepository;

import lombok.RequiredArgsConstructor;

/**
 * Service managing user account lifecycle and Keycloak credential provisioning:
 * - USER_CREATE (Sprint 1 Story #9 / 12.3, 13.1, MX-13)
 *
 * Implements:
 * 1. RBAC authorization by scope (University Admin, College/School Admin, Registrar).
 * 2. Rule MX-13: Principal never creates users.
 * 3. Subscription plan user limit enforcement (WF-14).
 * 4. Keycloak user provisioning with temporary password and must_change_password=true.
 * 5. Identity link and login identity persistence (app.user_account, app.user_identity_link).
 * 6. Initial role assignment if requested (app.user_role_assignment).
 * 7. DPDP Act 2023 / UIDAI masked national ID compliance [R2-34].
 */
@Service
@RequiredArgsConstructor
public class UserAccountService {

    private static final Logger log = LoggerFactory.getLogger(UserAccountService.class);

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.edu360.api.auth.TemporaryPasswordVault temporaryPasswordVault;

    private final UserAccountRepository userAccountRepository;
    private final UserIdentityLinkRepository userIdentityLinkRepository;
    private final TenantRepository tenantRepository;
    private final PlanRepository planRepository;
    private final PermissionEvaluatorService permissionEvaluatorService;
    private final KeycloakAdminClient keycloakAdminClient;
    private final RoleAssignmentService roleAssignmentService;
    private final AuditLogService auditLogService;
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setJdbc(org.springframework.jdbc.core.JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** F3: the standard student role depends on the institution type (STUDENT_SCHOOL or STUDENT_COLLEGE). */
    String studentRoleCode(UUID tenantId, UUID institutionId) {
        String type = jdbc == null ? null : jdbc.query(
                "SELECT institution_type FROM app.institution WHERE tenant_id=? AND institution_id=?",
                rs -> rs.next() ? rs.getString(1) : null, tenantId, institutionId);
        return type != null && type.toUpperCase(java.util.Locale.ROOT).contains("SCHOOL") ? "STUDENT_SCHOOL" : "STUDENT_COLLEGE";
    }

    @Autowired(required = false)
    private NotificationEmailPort notificationEmailPort;


    /**
     * Creates a new user account with Keycloak credentials and optional initial role (USER_CREATE).
     */
    @Transactional
    public CreateUserResponse createUser(RbacPrincipal principal, CreateUserRequest request) {
        return createUserInternal(principal, request, false, "USER_CREATE");
    }

    @Transactional
    public CreateUserResponse createUserWithWelcomeEmail(RbacPrincipal principal, CreateUserRequest request) {
        return createUserInternal(principal, request, true, "USER_CREATE");
    }

    /** Creates a guardian account within a validated student-family bulk import. */
    @Transactional
    public CreateUserResponse createUserForBulkImport(RbacPrincipal principal, CreateUserRequest request) {
        return createUserInternal(principal, request, false, "USER_BULK_UPLOAD");
    }

    private CreateUserResponse createUserInternal(RbacPrincipal principal, CreateUserRequest request,
            boolean queueWelcomeEmail, String actionCode) {
        Objects.requireNonNull(principal, "principal is required");
        Objects.requireNonNull(request, "request is required");

        UUID tenantId = principal.tenantId();

        // 1. Authorize action
        RbacScope actingScope = resolveActingScope(request);
        permissionEvaluatorService.authorize(
                principal,
                actionCode,
                actingScope,
                RbacTarget.NONE
        );

        // 1a. SYSTEM accounts are reserved: exactly one per tenant, created only by
        // TenantSystemActorProvisioner (which saves it directly, never through this path). 400.
        if (request.userType() == UserType.SYSTEM) {
            throw new IllegalArgumentException("A SYSTEM account is reserved and cannot be created.");
        }

        // 2. Enforce Plan Limits (WF-14)
        enforcePlanUserLimit(tenantId);

        // 3. Uniqueness checks
        String normalizedEmail = request.email() != null ? request.email().toLowerCase().trim() : null;
        if (normalizedEmail != null && userAccountRepository.existsByIdTenantIdAndEmail(tenantId, normalizedEmail)) {
            throw new DuplicateResourceException(
                    "A user with email '" + normalizedEmail + "' already exists in this tenant.",
                    "email"
            );
        }

        // A mobile is optional for every account except a parent or guardian: guardians are found and
        // matched by their mobile (guardian linking and bulk import look them up by it). The create-user
        // form applies the same rule.
        if (request.userType() == UserType.GUARDIAN && (request.mobile() == null || request.mobile().isBlank())) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Enter the guardian's mobile number.", "mobile");
        }

        if (request.mobile() != null && request.userType() == UserType.GUARDIAN
                && userAccountRepository.existsByIdTenantIdAndMobile(tenantId, request.mobile().trim())) {
            throw new DuplicateResourceException(
                    "A guardian with mobile number '" + request.mobile() + "' already exists in this tenant.",
                    "mobile"
            );
        }

        // 4. Resolve the tenant's own Keycloak realm. No made-up realm name (R7): a tenant without a
        // realm cannot sign anyone in, so the account is not created.
        String realm = tenantRepository.findById(tenantId)
                .map(Tenant::getKeycloakRealm)
                .filter(r -> !r.isBlank())
                .orElseThrow(() -> new KeycloakProvisioningException(
                        "Tenant " + tenantId + " has no sign-in realm, so no account can be provisioned."));

        // Sign-in identities are e-mail based (UsernameKind.EMAIL); an account with no e-mail could
        // never sign in, and making up an identity subject for it is forbidden (A-07, R7).
        if (normalizedEmail == null || normalizedEmail.isBlank()) {
            throw new IllegalArgumentException("email is required: every account needs a sign-in identity.");
        }

        // 5. Generate one-time temporary password
        String tempPassword = generateTemporaryPassword();

        // 6. Provision the user in the tenant's Keycloak realm BEFORE anything is saved. If Keycloak is
        // down or returns no id, the request fails with 503 (KeycloakProvisioningException) and no
        // user_account or user_identity_link row is written (A-07, BS-21). The exception propagates.
        String keycloakUserId = keycloakAdminClient.provisionUser(
                realm,
                request.displayName().trim(),
                normalizedEmail,
                tempPassword,
                true
        );
        if (keycloakUserId == null || keycloakUserId.isBlank()) {
            throw new KeycloakProvisioningException("Keycloak created no account id for this user; nothing was saved.");
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != TransactionSynchronization.STATUS_COMMITTED) {
                        try {
                            keycloakAdminClient.deleteUser(realm, keycloakUserId);
                        } catch (RuntimeException cleanupFailure) {
                            log.error("Could not remove orphan staff/user identity {} from realm {} after transaction rollback",
                                    keycloakUserId, realm, cleanupFailure);
                        }
                    }
                }
            });
        }
        log.info("Provisioned Keycloak account {} in realm '{}'", keycloakUserId, realm);

        // 7. Persist UserAccount (app.user_account)
        UUID userAccountId = UUID.randomUUID();
        UserAccount account = UserAccount.builder()
                .id(new UserAccountId(tenantId, userAccountId))
                .userType(request.userType())
                .displayName(request.displayName().trim())
                .email(normalizedEmail)
                .mobile(request.mobile() != null ? request.mobile().trim() : null)
                .status(UserAccountStatus.PENDING_ACTIVATION)
                // B3 / I-05 (R2-35, PD-1): a student's printed first-login password stops working 7 days after issue.
                .credentialExpiresAt(com.edu360.api.auth.PrintedPasswordPolicy.expiryFor(request.userType(), java.time.Instant.now()))
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build();

        UserAccount savedAccount = userAccountRepository.saveAndFlush(account);

        // 8. Persist UserIdentityLink (app.user_identity_link)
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

        userIdentityLinkRepository.saveAndFlush(identityLink);

        // 9. Assign initial role if requested
        String assignedRole = null;
        if (request.initialRoleCode() != null && !request.initialRoleCode().isBlank()) {
            AssignRoleRequest roleReq = new AssignRoleRequest(
                    null,
                    request.initialRoleCode(),
                    request.effectiveScopeType(),
                    request.institutionId(),
                    request.departmentId(),
                    null,
                    null
            );
            roleAssignmentService.assignRole(principal, userAccountId, roleReq);
            assignedRole = request.initialRoleCode().trim().toUpperCase();
        }

        // 10. Audit log
        auditLogService.record(
                AuditEventType.ACCOUNT_CREATED,
                null,
                principal.userAccountId().toString(),
                null,
                "Created user account " + savedAccount.getDisplayName() + " ("
                        + (normalizedEmail != null ? normalizedEmail : userAccountId) + ") in tenant " + tenantId
        );

        if (temporaryPasswordVault != null) {
            temporaryPasswordVault.store(tenantId, savedAccount.getId().getUserAccountId(), principal.userAccountId(), tempPassword);
        }
        if (!queueWelcomeEmail) {
            return CreateUserResponse.from(savedAccount, tempPassword, assignedRole);
        }

        boolean emailConfigured = false;
        try {
            emailConfigured = notificationEmailPort != null && notificationEmailPort.isConfigured();
        } catch (RuntimeException providerCheckFailure) {
            log.warn("Email provider status could not be checked for tenant {}", tenantId);
        }
        if (notificationEmailPort != null && TransactionSynchronizationManager.isSynchronizationActive()) {
            final String welcomeEmail = normalizedEmail;
            final String welcomeName = savedAccount.getDisplayName();
            final String welcomeSignInName = normalizedEmail;
            final UUID welcomeActorId = principal.userAccountId();
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() {
                    String welcomeInstitutionName = "EDU 360";
                    try {
                        welcomeInstitutionName = tenantRepository.findById(tenantId)
                                .map(Tenant::getTenantName).orElse("EDU 360");
                    } catch (RuntimeException tenantDetailsFailure) {
                        log.warn("Welcome email tenant name could not be loaded for tenant {}", tenantId);
                    }
                    try {
                        notificationEmailPort.enqueueWelcome(tenantId, welcomeActorId, welcomeEmail,
                                welcomeName, welcomeInstitutionName, welcomeSignInName);
                    } catch (RuntimeException emailQueueFailure) {
                        log.warn("Welcome email could not be queued for user {} in tenant {}", userAccountId, tenantId);
                    }
                }
            });
        }
        String emailMessage = emailConfigured
                ? "Your account was created. A welcome email will be attempted; your Admin will share sign-in details if it does not arrive. Contact EDU 360 support if you need help."
                : "Email is not set up yet. The person was created. Give them the password shown here, or ask EDU 360 support to switch email on.";
        return CreateUserResponse.from(savedAccount, tempPassword, assignedRole, emailMessage);
    }

    /**
     * Creates a student login using the institution-generated student code as the Keycloak
     * username. Students do not need an email address; the identity link records STUDENT_CODE.
     */
    @Transactional
    public CreateUserResponse createStudentAccount(RbacPrincipal principal, String displayName,
            String studentCode, UUID institutionId) {
        Objects.requireNonNull(principal, "principal is required");
        if (displayName == null || displayName.isBlank() || studentCode == null || studentCode.isBlank()
                || institutionId == null) {
            throw new IllegalArgumentException("Student name, student code and institution are required.");
        }
        UUID tenantId = principal.tenantId();
        RbacScope studentScope = RbacScope.institution(institutionId);
        boolean canCreateUser = permissionEvaluatorService.can(principal, "USER_CREATE", studentScope, RbacTarget.NONE).allowed();
        boolean canAdmitStudent = permissionEvaluatorService.can(principal, "SEAT_ALLOCATE", studentScope, RbacTarget.NONE).allowed();
        if (!canCreateUser && !canAdmitStudent) {
            permissionEvaluatorService.authorize(principal, "USER_CREATE", studentScope, RbacTarget.NONE);
        }
        enforcePlanUserLimit(tenantId);

        String realm = tenantRepository.findById(tenantId)
                .map(Tenant::getKeycloakRealm)
                .filter(r -> !r.isBlank())
                .orElseThrow(() -> new KeycloakProvisioningException(
                        "Tenant " + tenantId + " has no sign-in realm, so no account can be provisioned."));

        String tempPassword = generateTemporaryPassword();
        String keycloakUserId = keycloakAdminClient.provisionStudentUser(
                realm, displayName.trim(), studentCode.trim(), tempPassword, true);
        if (keycloakUserId == null || keycloakUserId.isBlank()) {
            throw new KeycloakProvisioningException("Keycloak created no student account id; nothing was saved.");
        }
        // Keycloak is outside the database transaction. If the enclosing student/profile/enrolment
        // transaction rolls back, remove the external identity so no orphan login remains.
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != TransactionSynchronization.STATUS_COMMITTED) {
                        try {
                            keycloakAdminClient.deleteUser(realm, keycloakUserId);
                        } catch (RuntimeException cleanupFailure) {
                            log.error("Could not remove orphan student identity {} from realm {} after transaction rollback",
                                    keycloakUserId, realm, cleanupFailure);
                        }
                    }
                }
            });
        }

        UUID userAccountId = UUID.randomUUID();
        UserAccount account = UserAccount.builder()
                .id(new UserAccountId(tenantId, userAccountId))
                .userType(UserType.STUDENT)
                .displayName(displayName.trim())
                .email(null)
                .mobile(null)
                .status(UserAccountStatus.PENDING_ACTIVATION)
                .credentialExpiresAt(com.edu360.api.auth.PrintedPasswordPolicy.expiryFor(
                        UserType.STUDENT, java.time.Instant.now()))
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build();
        UserAccount saved = userAccountRepository.save(account);

        userIdentityLinkRepository.save(UserIdentityLink.builder()
                .id(new UserIdentityLinkId(tenantId, UUID.randomUUID()))
                .userAccountId(userAccountId)
                .identityRealm(realm)
                .identitySubject(keycloakUserId)
                .usernameKind(UsernameKind.STUDENT_CODE)
                .status(IdentityLinkStatus.ACTIVE)
                .createdBy(principal.userAccountId())
                .updatedBy(principal.userAccountId())
                .build());

        roleAssignmentService.assignRole(principal, userAccountId,
                new AssignRoleRequest(null, studentRoleCode(tenantId, institutionId), ScopeType.INSTITUTION,
                        institutionId, null, null, null));

        auditLogService.record(AuditEventType.ACCOUNT_CREATED, null,
                principal.userAccountId().toString(), null,
                "Created student login for student code " + studentCode + " in tenant " + tenantId);
        if (temporaryPasswordVault != null) {
            temporaryPasswordVault.store(tenantId, saved.getId().getUserAccountId(), principal.userAccountId(), tempPassword);
        }
        return CreateUserResponse.from(saved, tempPassword, "STUDENT");
    }

    /**
     * WF-14 / E1-S5: at 100% of the tenant's user limit no more accounts can be created. The limit
     * is the tenant's own (which the Product Owner may have raised above the plan, E1-S3), falling
     * back to the plan's. Answered as 409 USER_LIMIT_REACHED so the screen can offer an upgrade.
     */
    private void enforcePlanUserLimit(UUID tenantId) {
        UserLimit limit = currentUserLimit(tenantId);
        if (limit.limit() != null && limit.active() >= limit.limit()) {
            throw new com.edu360.api.exception.ApiException(org.springframework.http.HttpStatus.CONFLICT,
                    "USER_LIMIT_REACHED",
                    "User limit reached: " + limit.active() + " of " + limit.limit()
                            + " active accounts are in use. Request an upgrade to add more [WF-14].");
        }
    }

    /** E1-S5: how many accounts are in use against the tenant's limit (null limit = no limit set). */
    public record UserLimit(Integer limit, long active, int percent) {
    }

    public UserLimit currentUserLimit(UUID tenantId) {
        // The reserved SYSTEM job actor (TenantSystemActorProvisioner) is not a person and never uses a seat.
        long active = userAccountRepository.countByIdTenantIdAndStatusNotAndUserTypeNot(
                tenantId, UserAccountStatus.DEACTIVATED, UserType.SYSTEM);
        Integer limit = tenantRepository.findById(tenantId)
                // 0 or empty means "not set on the tenant": fall back to the plan's limit.
                .map(tenant -> tenant.getUserLimit() != null && tenant.getUserLimit() > 0 ? tenant.getUserLimit()
                        : tenant.getPlanId() == null ? null
                        : planRepository.findById(tenant.getPlanId()).map(com.edu360.api.platform.Plan::getUserLimit).orElse(null))
                .orElse(null);
        int percent = limit == null || limit <= 0 ? 0 : (int) Math.min(999, (active * 100) / limit);
        return new UserLimit(limit, active, percent);
    }

    private RbacScope resolveActingScope(CreateUserRequest request) {
        ScopeType scope = request.effectiveScopeType();
        if (scope == ScopeType.INSTITUTION && request.institutionId() != null) {
            return RbacScope.institution(request.institutionId());
        }
        if (scope == ScopeType.DEPARTMENT && request.institutionId() != null && request.departmentId() != null) {
            return RbacScope.department(request.institutionId(), request.departmentId());
        }
        return RbacScope.tenant();
    }

    private String generateTemporaryPassword() {
        return com.edu360.api.auth.TemporaryPasswordGenerator.generate();
    }
}
