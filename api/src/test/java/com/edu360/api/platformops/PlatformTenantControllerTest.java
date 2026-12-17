package com.edu360.api.platformops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.PlatformPrincipal;
import com.edu360.api.config.keycloak.KeycloakAdminClient;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.institution.Institution;
import com.edu360.api.institution.InstitutionId;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.institution.LeaveApproverSettingRepository;
import com.edu360.api.platform.Plan;
import com.edu360.api.platform.PlanRepository;
import com.edu360.api.platform.PlatformRole;
import com.edu360.api.platformops.billing.Invoice;
import com.edu360.api.platformops.billing.InvoiceRepository;
import com.edu360.api.platformops.billing.dto.TenantActivationPaymentOptionResponse;
import com.edu360.api.platformops.dto.CreatePlanRequest;
import com.edu360.api.platformops.dto.PlanResponse;
import com.edu360.api.platformops.dto.TenantActivationReadinessResponse;
import com.edu360.api.platformops.dto.TenantActivationRequest;
import com.edu360.api.platformops.dto.TenantCreateRequest;
import com.edu360.api.platformops.dto.TenantLifecycleActionRequest;
import com.edu360.api.platformops.dto.TenantResponse;
import com.edu360.api.platformops.dto.TenantSettingsResponse;
import com.edu360.api.platformops.dto.UpdatePlanRequest;
import com.edu360.api.platformops.dto.UpdateTenantSettingsRequest;
import com.edu360.api.platformops.role.PlatformAuditWriter;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.TenantState;

/**
 * Action & Guard tests for TENANT_CREATE (Sprint 1 Story #48, CL-06, TE-01, TE-19).
 * Tests:
 * - ACT-TENANT_CREATE-ALLOW
 * - ACT-TENANT_CREATE-DENY
 * - ACT-TENANT_CREATE-SCOPE
 * - ACT-TENANT_CREATE-GUARD
 */
class PlatformTenantControllerTest {

    private TenantRepository tenantRepository;
    private PlanRepository planRepository;
    private KeycloakAdminClient keycloakAdminClient;
    private AuditLogService auditLogService;
    private LeaveApproverSettingRepository leaveApproverSettingRepository;
    private InstitutionRepository institutionRepository;
    private InvoiceRepository invoiceRepository;
    private PlatformAuditWriter platformAuditWriter;
    private PlatformPermissionService platformPermissionService;
    private TenantManagementService tenantManagementService;
    private PlatformTenantController controller;

    private static final UUID PLAN_ID = UUID.randomUUID();
    private static final UUID PLATFORM_USER_ID = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        tenantRepository = mock(TenantRepository.class);
        planRepository = mock(PlanRepository.class);
        keycloakAdminClient = mock(KeycloakAdminClient.class);
        when(keycloakAdminClient.provisionUser(any(), any(), any(), any(), anyBoolean())).thenReturn("kc-admin-sub");
        auditLogService = mock(AuditLogService.class);
        leaveApproverSettingRepository = mock(LeaveApproverSettingRepository.class);
        institutionRepository = mock(InstitutionRepository.class);
        invoiceRepository = mock(InvoiceRepository.class);
        platformAuditWriter = mock(PlatformAuditWriter.class);
        platformPermissionService = com.edu360.api.platformops.PlatformTestSupport.permissions(com.edu360.api.platformops.PlatformAccessLookup.standardRolesOnly());

        tenantManagementService = new TenantManagementService(
                tenantRepository,
                planRepository,
                keycloakAdminClient,
                leaveApproverSettingRepository,
                institutionRepository,
                null, null, null, null, null, null, null, invoiceRepository,
                platformAuditWriter
        );

        controller = new PlatformTenantController(platformPermissionService, tenantManagementService, org.mockito.Mockito.mock(com.edu360.api.idempotency.PlatformIdempotentExecutor.class));
    }

    private Authentication authFor(PlatformRole role) {
        PlatformPrincipal principal = new PlatformPrincipal(PLATFORM_USER_ID, role, "admin@edu360-platform.local", false);
        return new UsernamePasswordAuthenticationToken(principal, null, List.of());
    }

    private TenantCreateRequest sampleRequest() {
        return TenantCreateRequest.builder()
                .tenantName("Delhi World Public School")
                .tenantType("STANDALONE_SCHOOL")
                .planId(PLAN_ID)
                .subdomain("dwps-delhi")
                .isolationMode(IsolationMode.SHARED)
                .retentionMonths(12)
                .backupRetentionDays(90)
                .firstAdminName("Dr. Sunita Sharma")
                .firstAdminEmail("principal@dwps-delhi.edu")
                .firstAdminMobile("+919876543210")
                .firstAdminNationalIdLast4("4582")
                .timeZone("Asia/Kolkata")
                .dataRegion("IN")
                .build();
    }

    private Invoice paidInvoice(UUID invoiceId, UUID tenantId) {
        return Invoice.builder()
                .invoiceId(invoiceId)
                .tenantId(tenantId)
                .invoiceNumber("INV-2026-0001")
                .paymentReference("PAY-2026-X8841")
                .totalAmount(new BigDecimal("499.00"))
                .currencyCode("INR")
                .status("PAID")
                .paidAt(Instant.parse("2026-11-20T10:00:00Z"))
                .build();
    }

    private Plan samplePlan() {
        return Plan.builder()
                .planId(PLAN_ID)
                .planName("Standard School Plan")
                .pricingType("PER_STUDENT_YEAR")
                .priceAmount(new BigDecimal("499.00"))
                .currencyCode("INR")
                .userLimit(1000)
                .storageLimitGb(50)
                .smsLimit(5000)
                .apiLimit(10000)
                .status("ACTIVE")
                .rowVersion(1)
                .build();
    }

    // -------------------------------------------------------------------------
    // ACT-TENANT_CREATE-ALLOW
    // Platform Admin or Product Owner creates tenant; starts in TRIAL state
    // with 30-day trial and assigned Keycloak realm.
    // -------------------------------------------------------------------------
    @Test
    void act_tenantCreate_allow_forPlatformAdminAndProductOwner() {
        when(tenantRepository.findBySubdomain("dwps-delhi")).thenReturn(Optional.empty());
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(samplePlan()));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));

        TenantCreateRequest request = sampleRequest();
        ResponseEntity<TenantResponse> response = controller.createTenant(
                request, authFor(PlatformRole.PLATFORM_ADMIN)
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        TenantResponse body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.tenantName()).isEqualTo("Delhi World Public School");
        assertThat(body.subdomain()).isEqualTo("dwps-delhi");
        assertThat(body.state()).isEqualTo(TenantState.TRIAL);
        assertThat(body.keycloakRealm()).isEqualTo("dwps-delhi-realm");
        assertThat(body.isolationMode()).isEqualTo(IsolationMode.SHARED);
        assertThat(body.userLimit()).isEqualTo(1000);
        assertThat(body.firstAdminEmail()).isEqualTo("principal@dwps-delhi.edu");
        assertThat(body.firstAdminMobile()).isEqualTo("+919876543210");
        assertThat(body.firstAdminNationalIdLast4()).isEqualTo("4582");
        assertThat(body.trialEndsAt()).isAfter(Instant.now());

        verify(keycloakAdminClient).provisionRealm("dwps-delhi-realm", "Delhi World Public School");
        verify(tenantRepository).save(any(Tenant.class));
    }

    @Test
    void act_tenantCreate_rejectsIsolatedModeBeforeProvisioning() {
        TenantCreateRequest request = sampleRequest();
        request.setIsolationMode(IsolationMode.ISOLATED);

        com.edu360.api.exception.ApiException error = org.junit.jupiter.api.Assertions.assertThrows(
                com.edu360.api.exception.ApiException.class,
                () -> controller.createTenant(request, authFor(PlatformRole.PLATFORM_ADMIN)));

        assertThat(error.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(error.getErrorCode()).isEqualTo("ISOLATION_NOT_AVAILABLE");
        org.mockito.Mockito.verifyNoInteractions(keycloakAdminClient);
    }

    @Test
    void act_tenantCreate_rejectsReservedSubdomain() {
        TenantCreateRequest request = sampleRequest();
        request.setSubdomain("platform");

        com.edu360.api.exception.ApiException error = org.junit.jupiter.api.Assertions.assertThrows(
                com.edu360.api.exception.ApiException.class,
                () -> controller.createTenant(request, authFor(PlatformRole.PLATFORM_ADMIN)));

        assertThat(error.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(error.getErrorCode()).isEqualTo("SUBDOMAIN_RESERVED");
        org.mockito.Mockito.verifyNoInteractions(keycloakAdminClient);
    }

    @Test
    void act_tenantCreate_rejectsInvalidSubdomain() {
        TenantCreateRequest request = sampleRequest();
        request.setSubdomain("bad_name");

        com.edu360.api.exception.ApiException error = org.junit.jupiter.api.Assertions.assertThrows(
                com.edu360.api.exception.ApiException.class,
                () -> controller.createTenant(request, authFor(PlatformRole.PLATFORM_ADMIN)));

        assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(error.getErrorCode()).isEqualTo("SUBDOMAIN_INVALID");
        org.mockito.Mockito.verifyNoInteractions(keycloakAdminClient);
    }

    @Test
    void act_tenantCreate_provisionsFirstAdminAndRole() {
        com.edu360.api.identity.UserAccountRepository userRepo = mock(com.edu360.api.identity.UserAccountRepository.class);
        com.edu360.api.identity.UserIdentityLinkRepository linkRepo = mock(com.edu360.api.identity.UserIdentityLinkRepository.class);
        com.edu360.api.rbac.RoleDefinitionRepository roleDefRepo = mock(com.edu360.api.rbac.RoleDefinitionRepository.class);
        com.edu360.api.rbac.StandardRoleRepository stdRoleRepo = mock(com.edu360.api.rbac.StandardRoleRepository.class);
        com.edu360.api.rbac.StandardRoleActionRepository stdActionRepo = mock(com.edu360.api.rbac.StandardRoleActionRepository.class);
        com.edu360.api.rbac.RoleActionRepository roleActionRepo = mock(com.edu360.api.rbac.RoleActionRepository.class);
        com.edu360.api.rbac.UserRoleAssignmentRepository assignRepo = mock(com.edu360.api.rbac.UserRoleAssignmentRepository.class);

        when(userRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(linkRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(roleDefRepo.findByIdTenantIdAndRoleCode(any(), any())).thenReturn(Optional.empty());
        when(roleDefRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(assignRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        TenantManagementService serviceWithAdmin = new TenantManagementService(
                tenantRepository, planRepository, keycloakAdminClient,
                leaveApproverSettingRepository, institutionRepository,
                userRepo, linkRepo, roleDefRepo, stdRoleRepo, stdActionRepo, roleActionRepo, assignRepo,
                null, platformAuditWriter
        );
        PlatformTenantController testController = new PlatformTenantController(platformPermissionService, serviceWithAdmin, org.mockito.Mockito.mock(com.edu360.api.idempotency.PlatformIdempotentExecutor.class));

        when(tenantRepository.findBySubdomain("dwps-delhi")).thenReturn(Optional.empty());
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(samplePlan()));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<TenantResponse> response = testController.createTenant(
                sampleRequest(), authFor(PlatformRole.PLATFORM_ADMIN)
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        TenantResponse body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.firstAdminTemporaryPassword()).isNotNull();
        assertThat(body.firstAdminUserId()).isNotNull();

        verify(userRepo).save(any(com.edu360.api.identity.UserAccount.class));
        verify(linkRepo).save(any(com.edu360.api.identity.UserIdentityLink.class));
        verify(roleDefRepo).save(any(com.edu360.api.rbac.RoleDefinition.class));
        verify(assignRepo).save(any(com.edu360.api.rbac.UserRoleAssignment.class));
    }

    // -------------------------------------------------------------------------
    // ACT-TENANT_CREATE-DENY
    // Unauthorized platform roles (e.g. BILLING_MANAGER, SUPPORT_AGENT)
    // are rejected with 403 / UnauthorizedException.
    // -------------------------------------------------------------------------
    @Test
    void act_tenantCreate_deny_forUnauthorizedPlatformRoles() {
        TenantCreateRequest request = sampleRequest();

        assertThatThrownBy(() -> controller.createTenant(request, authFor(PlatformRole.BILLING_MANAGER)))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("does not hold action TENANT_CREATE");

        assertThatThrownBy(() -> controller.createTenant(request, authFor(PlatformRole.SUPPORT_MANAGER)))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("does not hold action TENANT_CREATE");
    }

    // -------------------------------------------------------------------------
    // ACT-TENANT_CREATE-SCOPE
    // Non-platform principal or unauthenticated caller is rejected.
    // -------------------------------------------------------------------------
    @Test
    void act_tenantCreate_scope_rejectsNonPlatformPrincipal() {
        TenantCreateRequest request = sampleRequest();
        Authentication nonPlatformAuth = new UsernamePasswordAuthenticationToken("tenant-user-string", null, List.of());

        assertThatThrownBy(() -> controller.createTenant(request, nonPlatformAuth))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("Platform credentials required");

        assertThatThrownBy(() -> controller.createTenant(request, null))
                .isInstanceOf(UnauthorizedException.class);
    }

    // -------------------------------------------------------------------------
    // ACT-TENANT_CREATE-GUARD
    // 1. Subdomain already taken -> DuplicateResourceException (409 Conflict)
    // 2. Plan does not exist -> IllegalArgumentException (400 Bad Request)
    // 3. Invalid tenant type -> IllegalArgumentException (400 Bad Request)
    // -------------------------------------------------------------------------
    @Test
    void act_tenantCreate_guard_rejectsDuplicateSubdomain() {
        when(tenantRepository.findBySubdomain("dwps-delhi"))
                .thenReturn(Optional.of(Tenant.builder().subdomain("dwps-delhi").build()));

        TenantCreateRequest request = sampleRequest();

        assertThatThrownBy(() -> controller.createTenant(request, authFor(PlatformRole.PLATFORM_ADMIN)))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void act_tenantCreate_guard_rejectsMissingPlan() {
        when(tenantRepository.findBySubdomain("dwps-delhi")).thenReturn(Optional.empty());
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.empty());

        TenantCreateRequest request = sampleRequest();

        assertThatThrownBy(() -> controller.createTenant(request, authFor(PlatformRole.PLATFORM_ADMIN)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not exist");
    }

    @Test
    void act_tenantCreate_guard_rejectsInvalidTenantType() {
        when(tenantRepository.findBySubdomain("dwps-delhi")).thenReturn(Optional.empty());

        TenantCreateRequest request = sampleRequest();
        request.setTenantType("INVALID_TYPE");

        assertThatThrownBy(() -> controller.createTenant(request, authFor(PlatformRole.PLATFORM_ADMIN)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid tenant type");
    }

    @Test
    void act_tenantCreate_guard_rejectsPrincipalPlusAdminUntilItExists() {
        when(tenantRepository.findBySubdomain("dwps-delhi")).thenReturn(Optional.empty());

        TenantCreateRequest request = sampleRequest();
        request.setFirstUserRole(com.edu360.api.platformops.dto.FirstUserRole.PRINCIPAL_ADMIN);

        assertThatThrownBy(() -> controller.createTenant(request, authFor(PlatformRole.PLATFORM_ADMIN)))
                .isInstanceOf(com.edu360.api.exception.BusinessRuleViolationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "FIRST_USER_ROLE_NOT_AVAILABLE");
        // Refused before any plan lookup or tenant write, so nothing half-built is left behind.
        org.mockito.Mockito.verify(planRepository, org.mockito.Mockito.never()).findById(any());
    }

    @Test
    void firstUserRoleDefaultsToAdminWhenTheRequestOmitsIt() {
        assertThat(sampleRequest().getFirstUserRole()).isEqualTo(com.edu360.api.platformops.dto.FirstUserRole.ADMIN);
    }

    // -------------------------------------------------------------------------
    // Plan listing endpoint: GET /v1/platform/plans
    // -------------------------------------------------------------------------
    @Test
    void listPlans_returnsActivePlans() {
        when(planRepository.findByStatusOrderByPlanNameAsc("ACTIVE"))
                .thenReturn(List.of(samplePlan()));

        ResponseEntity<List<PlanResponse>> response = controller.listPlans(authFor(PlatformRole.PLATFORM_ADMIN));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).hasSize(1);
        assertThat(response.getBody().get(0).planName()).isEqualTo("Standard School Plan");
    }

    // -------------------------------------------------------------------------
    // TENANT_ACTIVATE tests (Story #49, Action Code #203)
    // -------------------------------------------------------------------------
    @Test
    void activationPaymentOptionsReturnOnlyPaidInvoicesForTheTenant() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = Tenant.builder()
                .tenantId(tenantId)
                .tenantName("Delhi World Public School")
                .planId(PLAN_ID)
                .state(TenantState.TRIAL)
                .subdomain("dwps-delhi")
                .timeZone("Asia/Kolkata")
                .dataRegion("IN")
                .build();
        UUID paidId = UUID.randomUUID();
        Invoice paid = paidInvoice(paidId, tenantId);
        Invoice sent = Invoice.builder()
                .invoiceId(UUID.randomUUID())
                .tenantId(tenantId)
                .invoiceNumber("INV-2026-0002")
                .status("SENT")
                .build();
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(invoiceRepository.findByTenantIdOrderByCreatedAtDesc(tenantId)).thenReturn(List.of(paid, sent));

        ResponseEntity<List<TenantActivationPaymentOptionResponse>> response =
                controller.listActivationPayments(tenantId, authFor(PlatformRole.PRODUCT_OWNER));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).hasSize(1);
        assertThat(response.getBody().get(0).invoiceId()).isEqualTo(paidId);
        assertThat(response.getBody().get(0).paymentReference()).isEqualTo("PAY-2026-X8841");
    }

    @Test
    void activationPaymentOptionsRequireTenantActivationPermission() {
        assertThatThrownBy(() -> controller.listActivationPayments(UUID.randomUUID(), authFor(PlatformRole.PLATFORM_ADMIN)))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void activationReadinessExplainsPrincipalApproverBlockerAndResolutionPath() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = Tenant.builder()
                .tenantId(tenantId)
                .tenantType("STANDALONE_SCHOOL")
                .state(TenantState.TRIAL)
                .build();
        UUID institutionId = UUID.randomUUID();
        Institution institution = new Institution();
        institution.setId(new InstitutionId(tenantId, institutionId));
        institution.setInstitutionName("Main School");

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(invoiceRepository.existsByTenantIdAndStatus(tenantId, "PAID")).thenReturn(true);
        when(institutionRepository.findByIdTenantIdAndStatusIn(eq(tenantId), any())).thenReturn(List.of(institution));
        when(leaveApproverSettingRepository.existsByIdTenantIdAndSubjectRoleAndInstitutionIdAndStatus(
                tenantId, "PRINCIPAL", institutionId, "ACTIVE")).thenReturn(false);

        ResponseEntity<TenantActivationReadinessResponse> response =
                controller.getActivationReadiness(tenantId, authFor(PlatformRole.PRODUCT_OWNER));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().ready()).isFalse();
        assertThat(response.getBody().blockers()).singleElement().satisfies(blocker -> {
            assertThat(blocker.code()).isEqualTo("PRINCIPAL_LEAVE_APPROVER_MISSING");
            assertThat(blocker.description()).contains("Main School");
            assertThat(blocker.requiredRole()).isEqualTo("Institution Administrator");
            assertThat(blocker.resolutionPath()).isEqualTo("/university/institutions/" + institutionId);
        });
    }

    @Test
    void activateTenantRejectsPaidInvoiceBelongingToAnotherTenant() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = Tenant.builder().tenantId(tenantId).planId(PLAN_ID).state(TenantState.TRIAL).build();
        UUID invoiceId = UUID.randomUUID();
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(invoiceRepository.findById(invoiceId)).thenReturn(Optional.of(paidInvoice(invoiceId, UUID.randomUUID())));

        assertThatThrownBy(() -> controller.activateTenant(
                tenantId, new TenantActivationRequest(invoiceId, "Test"), authFor(PlatformRole.PRODUCT_OWNER)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("belonging to this tenant");
    }

    @Test
    void activateTenantRejectsUnpaidInvoice() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = Tenant.builder().tenantId(tenantId).planId(PLAN_ID).state(TenantState.TRIAL).build();
        UUID invoiceId = UUID.randomUUID();
        Invoice unpaid = Invoice.builder().invoiceId(invoiceId).tenantId(tenantId).status("SENT").build();
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(invoiceRepository.findById(invoiceId)).thenReturn(Optional.of(unpaid));

        assertThatThrownBy(() -> controller.activateTenant(
                tenantId, new TenantActivationRequest(invoiceId, "Test"), authFor(PlatformRole.PRODUCT_OWNER)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("verified paid invoice");
    }

    @Test
    void activateTenant_allowsProductOwnerWhenNoBlockers() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = Tenant.builder()
                .tenantId(tenantId)
                .tenantName("Delhi World Public School")
                .tenantType("STANDALONE_SCHOOL")
                .planId(PLAN_ID)
                .state(TenantState.TRIAL)
                .isolationMode(IsolationMode.ISOLATED)
                .subdomain("dwps-delhi")
                .timeZone("Asia/Kolkata")
                .dataRegion("IN")
                .build();

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(samplePlan()));
        when(institutionRepository.findByIdTenantIdAndStatusIn(eq(tenantId), any())).thenReturn(List.of());
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));

        UUID invoiceId = UUID.randomUUID();
        when(invoiceRepository.findById(invoiceId)).thenReturn(Optional.of(paidInvoice(invoiceId, tenantId)));
        TenantActivationRequest request = new TenantActivationRequest(invoiceId, "Payment confirmed");
        ResponseEntity<TenantResponse> response = controller.activateTenant(
                tenantId, request, authFor(PlatformRole.PRODUCT_OWNER));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().state()).isEqualTo(TenantState.ACTIVE);

        verify(platformAuditWriter).record(any(PlatformPrincipal.class), eq(tenantId), eq("TENANT_ACTIVATED"), eq("UPDATE"),
                eq("TENANT_ACTIVATE"), eq("TENANT"), eq(tenantId), eq("SUCCESS"), any());
    }

    @Test
    void activateTenant_deniesWhenPrincipalHasNoPermission() {
        UUID tenantId = UUID.randomUUID();

        assertThatThrownBy(() -> controller.activateTenant(
                tenantId, new TenantActivationRequest(UUID.randomUUID(), "Test"), authFor(PlatformRole.SUPPORT_MANAGER)))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void activateTenant_guardsUniversityGroupAgainstMissingVCLeaveApprover() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = Tenant.builder()
                .tenantId(tenantId)
                .tenantName("Northbridge University")
                .tenantType("UNIVERSITY_GROUP")
                .planId(PLAN_ID)
                .state(TenantState.TRIAL)
                .isolationMode(IsolationMode.ISOLATED)
                .subdomain("northbridge")
                .timeZone("Asia/Kolkata")
                .dataRegion("IN")
                .build();

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(samplePlan()));
        when(leaveApproverSettingRepository.existsByIdTenantIdAndSubjectRoleAndStatus(tenantId, "VICE_CHANCELLOR", "ACTIVE"))
                .thenReturn(false);

        UUID invoiceId = UUID.randomUUID();
        when(invoiceRepository.findById(invoiceId)).thenReturn(Optional.of(paidInvoice(invoiceId, tenantId)));
        assertThatThrownBy(() -> controller.activateTenant(
                tenantId, new TenantActivationRequest(invoiceId, "Test"), authFor(PlatformRole.PRODUCT_OWNER)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Vice-Chancellor leave approver missing");
    }

    @Test
    void activateTenant_guardsAgainstMissingPrincipalLeaveApprover() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = Tenant.builder()
                .tenantId(tenantId)
                .tenantName("Northbridge University")
                .tenantType("STANDALONE_COLLEGE")
                .planId(PLAN_ID)
                .state(TenantState.TRIAL)
                .isolationMode(IsolationMode.ISOLATED)
                .subdomain("northbridge-college")
                .timeZone("Asia/Kolkata")
                .dataRegion("IN")
                .build();

        UUID instId = UUID.randomUUID();
        Institution inst = Institution.builder()
                .id(new InstitutionId(tenantId, instId))
                .institutionName("College of Science")
                .institutionType("COLLEGE")
                .status("ACTIVE")
                .build();

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(samplePlan()));
        when(institutionRepository.findByIdTenantIdAndStatusIn(eq(tenantId), any())).thenReturn(List.of(inst));
        when(leaveApproverSettingRepository.existsByIdTenantIdAndSubjectRoleAndInstitutionIdAndStatus(tenantId, "PRINCIPAL", instId, "ACTIVE"))
                .thenReturn(false);

        UUID invoiceId = UUID.randomUUID();
        when(invoiceRepository.findById(invoiceId)).thenReturn(Optional.of(paidInvoice(invoiceId, tenantId)));
        assertThatThrownBy(() -> controller.activateTenant(
                tenantId, new TenantActivationRequest(invoiceId, "Test"), authFor(PlatformRole.PRODUCT_OWNER)))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Principal leave approver missing");
    }

    @Test
    void ALLOW_productOwnerCreatesPlanWithPricing() {
        when(planRepository.save(any(Plan.class))).thenAnswer(inv -> inv.getArgument(0));

        CreatePlanRequest request = new CreatePlanRequest(
                "Custom High School Plan",
                "PER_STUDENT_YEAR",
                new BigDecimal("650.00"),
                "INR",
                1200,
                60,
                6000,
                12000,
                2,
                true,
                true,
                6,
                new BigDecimal("0.05"),
                new BigDecimal("12.50")
        );

        ResponseEntity<PlanResponse> response = controller.createPlan(request, authFor(PlatformRole.PRODUCT_OWNER));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().planName()).isEqualTo("Custom High School Plan");
        assertThat(response.getBody().priceAmount()).isEqualTo(new BigDecimal("650.00"));
        assertThat(response.getBody().customDomainAllowed()).isTrue();
        assertThat(response.getBody().brandingColorsAllowed()).isTrue();
        assertThat(response.getBody().billingCycleMonths()).isEqualTo(6);
        assertThat(response.getBody().smsUnitAmount()).isEqualByComparingTo("0.05");
        assertThat(response.getBody().storageUnitAmountPerGb()).isEqualByComparingTo("12.50");
        verify(platformAuditWriter).record(any(PlatformPrincipal.class), eq("CREATE"), eq("PLAN_MANAGE"), eq("PLAN"), eq(response.getBody().planId()));
    }

    @Test
    void DENY_platformAdminCannotCreatePlanWithPricing_RuleF4() {
        CreatePlanRequest request = new CreatePlanRequest(
                "School Tier A",
                "PER_STUDENT_YEAR",
                new BigDecimal("500.00"),
                "INR",
                1000,
                50,
                5000,
                10000,
                1,
                false,
                false,
                12,
                null,
                null
        );

        assertThatThrownBy(() -> controller.createPlan(request, authFor(PlatformRole.PLATFORM_ADMIN)))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining("Rule [F-4]");
    }

    @Test
    void ALLOW_platformAdminUpdatesPlanLimitsWithoutPriceChange() {
        UUID planId = UUID.randomUUID();
        Plan existing = samplePlan();
        existing.setPlanId(planId);

        when(planRepository.findById(planId)).thenReturn(Optional.of(existing));
        when(planRepository.save(any(Plan.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdatePlanRequest request = new UpdatePlanRequest(
                "Updated Standard Plan",
                null, // priceAmount: Platform Admin omits price; existing price must remain unchanged
                null, // pricingType
                null, // currencyCode
                2000, // userLimit
                100, // storageLimitGb
                10000, // smsLimit
                20000, // apiLimit
                3, // maxInstitutions
                null, // customDomainAllowed
                null, // brandingColorsAllowed
                null, // billingCycleMonths
                null, // smsUnitAmount
                null, // storageUnitAmountPerGb
                "ACTIVE"
        );
        ResponseEntity<PlanResponse> response = controller.updatePlan(planId, request, "\"1\"", authFor(PlatformRole.PLATFORM_ADMIN));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().planName()).isEqualTo("Updated Standard Plan");
        assertThat(response.getBody().userLimit()).isEqualTo(2000);
        assertThat(response.getBody().priceAmount()).isEqualByComparingTo(existing.getPriceAmount());
        verify(platformAuditWriter).record(any(PlatformPrincipal.class), org.mockito.ArgumentMatchers.isNull(),
                eq("PLAN_UPDATED"), eq("UPDATE"), eq("PLAN_MANAGE"), eq("PLAN"), eq(planId),
                eq(com.edu360.api.platformops.role.PlatformAuditWriter.SUCCESS), any());
    }

    @Test
    void DENY_platformAdminCannotAlterPlanPrice_RuleF4() {
        UUID planId = UUID.randomUUID();
        Plan existing = samplePlan();
        existing.setPlanId(planId);

        when(planRepository.findById(planId)).thenReturn(Optional.of(existing));

        UpdatePlanRequest request = new UpdatePlanRequest(
                "Standard Plan",
                new BigDecimal("9999.00"), // altered price!
                null,
                "INR",
                1000,
                50,
                5000,
                10000,
                1,
                null,
                null,
                null,
                null,
                null,
                "ACTIVE"
        );

        com.edu360.api.exception.ApiException error = org.junit.jupiter.api.Assertions.assertThrows(
                com.edu360.api.exception.ApiException.class,
                () -> controller.updatePlan(planId, request, "\"1\"", authFor(PlatformRole.PLATFORM_ADMIN)));
        assertThat(error.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(error.getErrorCode()).isEqualTo("PRICE_CHANGE_PO_ONLY");
        verify(platformAuditWriter).recordDenied(any(PlatformPrincipal.class), eq("PLAN_MANAGE"), eq("PLAN"), eq(planId));
    }

    @Test
    void DENY_platformAdminCannotSetSmsOrStorageUnitPricing() {
        UUID planId = UUID.randomUUID();
        Plan existing = samplePlan();
        existing.setPlanId(planId);
        when(planRepository.findById(planId)).thenReturn(Optional.of(existing));

        UpdatePlanRequest request = new UpdatePlanRequest(
                null, null, null, null, null, null, null, null, null,
                null, null, null, new BigDecimal("0.10"), null, null
        );

        com.edu360.api.exception.ApiException error = org.junit.jupiter.api.Assertions.assertThrows(
                com.edu360.api.exception.ApiException.class,
                () -> controller.updatePlan(planId, request, "\"1\"", authFor(PlatformRole.PLATFORM_ADMIN)));
        assertThat(error.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(error.getErrorCode()).isEqualTo("PRICE_CHANGE_PO_ONLY");
        verify(platformAuditWriter).recordDenied(any(PlatformPrincipal.class), eq("PLAN_MANAGE"), eq("PLAN"), eq(planId));
    }

    @Test
    void DENY_platformAdminCannotAlterCurrencyOrPricingType() {
        UUID planId = UUID.randomUUID();
        Plan existing = samplePlan();
        existing.setPlanId(planId);
        when(planRepository.findById(planId)).thenReturn(Optional.of(existing));

        UpdatePlanRequest request = new UpdatePlanRequest(
                null, null, "FLAT", "USD", null, null, null, null, null,
                null, null, null, null, null, null
        );
        com.edu360.api.exception.ApiException error = org.junit.jupiter.api.Assertions.assertThrows(
                com.edu360.api.exception.ApiException.class,
                () -> controller.updatePlan(planId, request, "\"1\"", authFor(PlatformRole.PLATFORM_ADMIN)));
        assertThat(error.getErrorCode()).isEqualTo("PRICE_CHANGE_PO_ONLY");
        verify(platformAuditWriter).recordDenied(any(PlatformPrincipal.class), eq("PLAN_MANAGE"), eq("PLAN"), eq(planId));
    }


    @Test
    void getPlanReturnsStrongEtagFromRowVersion() {
        UUID planId = UUID.randomUUID();
        Plan plan = samplePlan();
        plan.setPlanId(planId);
        plan.setRowVersion(4);
        when(planRepository.findById(planId)).thenReturn(Optional.of(plan));

        ResponseEntity<PlanResponse> response = controller.getPlan(planId, authFor(PlatformRole.PLATFORM_ADMIN));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getETag()).isEqualTo("\"4\"");
        assertThat(response.getBody().rowVersion()).isEqualTo(4);
    }

    @Test
    void updatePlanRejectsStaleIfMatchVersion() {
        UUID planId = UUID.randomUUID();
        Plan plan = samplePlan();
        plan.setPlanId(planId);
        plan.setRowVersion(4);
        when(planRepository.findById(planId)).thenReturn(Optional.of(plan));
        UpdatePlanRequest request = new UpdatePlanRequest(
                "Updated Standard Plan", null, null, null, 2000, null, null, null, null,
                null, null, null, null, null, null);

        com.edu360.api.exception.ApiException error = org.junit.jupiter.api.Assertions.assertThrows(
                com.edu360.api.exception.ApiException.class,
                () -> controller.updatePlan(planId, request, "\"3\"", authFor(PlatformRole.PLATFORM_ADMIN)));

        assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(error.getErrorCode()).isEqualTo("VERSION_CONFLICT");
        verify(planRepository, org.mockito.Mockito.never()).save(any(Plan.class));
    }

    /** E8-S5: suspend over HTTP needs the tenant's current version; missing → 428, stale → 409, current → bumped. */
    @Test
    void E8S5_suspendRequiresCurrentIfMatchAndReturnsTheNewVersion() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = Tenant.builder()
                .tenantId(tenantId)
                .tenantName("Doon Valley Academy")
                .planId(PLAN_ID)
                .state(TenantState.ACTIVE)
                .subdomain("doon-valley")
                .timeZone("Asia/Kolkata")
                .dataRegion("IN")
                .build();
        tenant.setRowVersion(4);
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(samplePlan()));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));
        PlatformPrincipal po = (PlatformPrincipal) authFor(PlatformRole.PRODUCT_OWNER).getPrincipal();

        com.edu360.api.exception.ApiException missing = org.junit.jupiter.api.Assertions.assertThrows(
                com.edu360.api.exception.ApiException.class,
                () -> tenantManagementService.suspendTenant(tenantId, "Overdue", po, null));
        assertThat(missing.getStatus()).isEqualTo(HttpStatus.PRECONDITION_REQUIRED);
        assertThat(missing.getErrorCode()).isEqualTo("IF_MATCH_REQUIRED");

        com.edu360.api.exception.ApiException stale = org.junit.jupiter.api.Assertions.assertThrows(
                com.edu360.api.exception.ApiException.class,
                () -> tenantManagementService.suspendTenant(tenantId, "Overdue", po, "\"3\""));
        assertThat(stale.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(stale.getErrorCode()).isEqualTo("VERSION_CONFLICT");
        verify(tenantRepository, org.mockito.Mockito.never()).save(any(Tenant.class));
        assertThat(tenant.getState()).isEqualTo(TenantState.ACTIVE);

        TenantResponse ok = tenantManagementService.suspendTenant(tenantId, "Overdue", po, "\"4\"");
        assertThat(ok.state()).isEqualTo(TenantState.SUSPENDED);
        // Matches what the platform.fn_touch trigger writes, so the next If-Match the screen sends is correct.
        assertThat(ok.rowVersion()).isEqualTo(5);
    }

    /** E8-S5: a stale archive is refused before any state change. */
    @Test
    void E8S5_archiveWithStaleVersionIsRefused() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = Tenant.builder()
                .tenantId(tenantId)
                .tenantName("Doon Valley Academy")
                .planId(PLAN_ID)
                .state(TenantState.SUSPENDED)
                .subdomain("doon-valley")
                .timeZone("Asia/Kolkata")
                .dataRegion("IN")
                .build();
        tenant.setRowVersion(2);
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        PlatformPrincipal po = (PlatformPrincipal) authFor(PlatformRole.PRODUCT_OWNER).getPrincipal();

        com.edu360.api.exception.ApiException stale = org.junit.jupiter.api.Assertions.assertThrows(
                com.edu360.api.exception.ApiException.class,
                () -> tenantManagementService.archiveTenant(tenantId, "Closed", po, "\"1\""));
        assertThat(stale.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(tenant.getState()).isEqualTo(TenantState.SUSPENDED);
        verify(tenantRepository, org.mockito.Mockito.never()).save(any(Tenant.class));
    }

    @Test
    void ALLOW_productOwnerSuspendsAndReactivatesTenant() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = Tenant.builder()
                .tenantId(tenantId)
                .tenantName("Doon Valley Academy")
                .planId(PLAN_ID)
                .state(TenantState.ACTIVE)
                .subdomain("doon-valley")
                .timeZone("Asia/Kolkata")
                .dataRegion("IN")
                .build();

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(samplePlan()));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));

        // Suspend
        ResponseEntity<TenantResponse> suspendRes = controller.suspendTenant(
                tenantId, new TenantLifecycleActionRequest("Overdue fee settlement"), authFor(PlatformRole.PRODUCT_OWNER));
        assertThat(suspendRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(suspendRes.getBody().state()).isEqualTo(TenantState.SUSPENDED);
        assertThat(tenant.getSuspendedAt()).isNotNull();
        assertThat(tenant.getArchivedAt()).isNull();
        verify(platformAuditWriter).record(any(PlatformPrincipal.class), eq(tenantId), eq("TENANT_SUSPENDED"), eq("TENANT_SUSPEND_ARCHIVE"), eq("TENANT"), eq(tenantId));

        // Reactivate
        ResponseEntity<TenantResponse> reactivateRes = controller.reactivateTenant(
                tenantId, authFor(PlatformRole.PRODUCT_OWNER));
        assertThat(reactivateRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reactivateRes.getBody().state()).isEqualTo(TenantState.ACTIVE);
        assertThat(tenant.getSuspendedAt()).isNull();
        assertThat(tenant.getArchivedAt()).isNull();
        verify(platformAuditWriter).record(any(PlatformPrincipal.class), eq(tenantId), eq("TENANT_REACTIVATED"), eq("TENANT_SUSPEND_ARCHIVE"), eq("TENANT"), eq(tenantId));
    }

    @Test
    void ALLOW_productOwnerArchivesTenant() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = Tenant.builder()
                .tenantId(tenantId)
                .tenantName("Old Hilltop School")
                .planId(PLAN_ID)
                .state(TenantState.ACTIVE)
                .subdomain("old-hilltop")
                .timeZone("Asia/Kolkata")
                .dataRegion("IN")
                .build();

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(samplePlan()));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<TenantResponse> archiveRes = controller.archiveTenant(
                tenantId, new TenantLifecycleActionRequest("Institution merger closed"), authFor(PlatformRole.PRODUCT_OWNER));
        assertThat(archiveRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(archiveRes.getBody().state()).isEqualTo(TenantState.ARCHIVED);
        assertThat(tenant.getArchivedAt()).isNotNull();
        assertThat(tenant.getSuspendedAt()).isNull();
        verify(platformAuditWriter).record(any(PlatformPrincipal.class), eq(tenantId), eq("TENANT_ARCHIVED"), eq("TENANT_SUSPEND_ARCHIVE"), eq("TENANT"), eq(tenantId));
    }

    @Test
    void ALLOW_platformAdminUpdatesTenantSettings() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = Tenant.builder()
                .tenantId(tenantId)
                .tenantName("Northbridge University")
                .planId(PLAN_ID)
                .state(TenantState.ACTIVE)
                .subdomain("northbridge")
                .timeZone("Asia/Kolkata")
                .dataRegion("IN")
                .analyticsOptOut(false)
                .userLimit(500)
                .build();

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        // E1-S3: a custom domain needs a plan that includes it, and a Platform Admin stays within the plan.
        Plan plan = samplePlan();
        plan.setCustomDomainAllowed(true);
        when(planRepository.findById(PLAN_ID)).thenReturn(Optional.of(plan));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateTenantSettingsRequest request = new UpdateTenantSettingsRequest(
                "Asia/Kolkata",
                "IN",
                true, // opt out of platform analytics [Rule PV-07]
                "portal.northbridge.edu",
                800,
                40,
                null,
                null
        );

        ResponseEntity<TenantSettingsResponse> response = controller.updateTenantSettings(
                tenantId, request, authFor(PlatformRole.PLATFORM_ADMIN));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().analyticsOptOut()).isTrue();
        assertThat(response.getBody().customDomain()).isEqualTo("portal.northbridge.edu");
        assertThat(response.getBody().userLimit()).isEqualTo(800);
        // E1-S3: the audit row now carries the old and new values.
        verify(platformAuditWriter).record(any(PlatformPrincipal.class), eq(tenantId), eq("TENANT_SETTINGS_UPDATED"),
                eq("UPDATE"), eq("TENANT_SETTINGS"), eq("TENANT"), eq(tenantId), eq("SUCCESS"),
                org.mockito.ArgumentMatchers.argThat(changes -> changes.containsKey("userLimit")));
    }

    @Test
    void DENY_unauthorizedRoleForLifecycleAndPlan() {
        UUID tenantId = UUID.randomUUID();
        Authentication supportAuth = authFor(PlatformRole.SUPPORT_MANAGER);

        assertThatThrownBy(() -> controller.createPlan(
                new CreatePlanRequest("Test", "FLAT", BigDecimal.ZERO, "INR", null, null, null, null, null, null, null, null, null, null),
                supportAuth))
                .isInstanceOf(UnauthorizedException.class);

        assertThatThrownBy(() -> controller.suspendTenant(
                tenantId, new TenantLifecycleActionRequest("test"), supportAuth))
                .isInstanceOf(UnauthorizedException.class);

        assertThatThrownBy(() -> controller.getTenantSettings(tenantId, supportAuth))
                .isInstanceOf(UnauthorizedException.class);
    }
}
