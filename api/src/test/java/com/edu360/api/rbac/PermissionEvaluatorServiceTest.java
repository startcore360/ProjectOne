package com.edu360.api.rbac;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.edu360.api.exception.UnauthorizedException;

/**
 * Unit tests for PermissionEvaluatorService, with every repository mocked out - no real
 * Postgres/H2 schema is touched (see the test-profile's ddl-auto=none: these entities map onto
 * ref./app. tables H2 cannot create, so exercising them needs mocks, not a loaded context).
 *
 * The codebase's own existing style for this kind of test is descriptive camelCase method
 * names (see AuthServiceTest - there is no "ACT-&lt;ACTION&gt;-ALLOW/DENY/SCOPE/GUARD" naming
 * convention actually in use anywhere in this repository today). Method names and the trailing
 * comment on each test below spell out which of the four required cases (ALLOW/DENY/SCOPE/
 * GUARD) it covers, so the intent is explicit without inventing a prefix style this project
 * does not otherwise use.
 */
@ExtendWith(MockitoExtension.class)
class PermissionEvaluatorServiceTest {

    @Mock private ActionCatalogRepository actionCatalogRepository;
    @Mock private UserRoleAssignmentRepository userRoleAssignmentRepository;
    @Mock private RoleActionRepository roleActionRepository;
    @Mock private RoleDefinitionRepository roleDefinitionRepository;

    private PermissionEvaluatorService evaluator;

    private static final UUID TENANT_ID = UUID.randomUUID();
    private static final UUID USER_ACCOUNT_ID = UUID.randomUUID();
    private static final UUID ROLE_DEFINITION_ID = UUID.randomUUID();
    private static final UUID INSTITUTION_ID = UUID.randomUUID();
    private static final UUID OTHER_INSTITUTION_ID = UUID.randomUUID();
    private static final UUID DEPARTMENT_ID = UUID.randomUUID();

    private static final String USER_CREATE = "USER_CREATE";
    private static final String GUARDIAN_CHANGE_APPROVE = "GUARDIAN_CHANGE_APPROVE";

    private void configureGrantedAction(String actionCode, boolean approval, String roleCode, boolean departmentScope) {
        evaluator = new PermissionEvaluatorService(actionCatalogRepository, userRoleAssignmentRepository,
                roleActionRepository, roleDefinitionRepository, null, null);
        when(actionCatalogRepository.findById(actionCode)).thenReturn(Optional.of(action(actionCode, approval)));
        UserRoleAssignment assignment = departmentScope
                ? UserRoleAssignment.builder()
                    .id(new UserRoleAssignmentId(TENANT_ID, UUID.randomUUID()))
                    .userAccountId(USER_ACCOUNT_ID).roleDefinitionId(ROLE_DEFINITION_ID)
                    .scopeType(ScopeType.DEPARTMENT).institutionId(INSTITUTION_ID).departmentId(DEPARTMENT_ID)
                    .effectiveFrom(Instant.now().minusSeconds(3600)).status(AssignmentStatus.ACTIVE).build()
                : activeAssignment(INSTITUTION_ID);
        UUID departmentId = assignment.getDepartmentId();
        when(userRoleAssignmentRepository.findByIdTenantIdAndUserAccountIdAndScopeTypeAndInstitutionIdAndDepartmentIdAndStatus(
                TENANT_ID, USER_ACCOUNT_ID, assignment.getScopeType(), INSTITUTION_ID, departmentId, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(assignment));
        RoleDefinition role = RoleDefinition.builder()
                .id(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID))
                .roleCode(roleCode).roleName(roleCode).roleOrigin(RoleOrigin.STANDARD)
                .roleLevel(RoleLevel.COLLEGE).status(RoleDefinitionStatus.ACTIVE).build();
        when(roleDefinitionRepository.findById(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID)))
                .thenReturn(Optional.of(role));
        when(roleActionRepository.existsByIdTenantIdAndRoleDefinitionIdAndActionCode(
                TENANT_ID, ROLE_DEFINITION_ID, actionCode)).thenReturn(true);
    }

    private void init() {
        evaluator = new PermissionEvaluatorService(actionCatalogRepository, userRoleAssignmentRepository, roleActionRepository);
    }

    private ActionCatalog action(String code, boolean isApproval) {
        ActionCatalog a = new ActionCatalog();
        setField(a, "actionCode", code);
        setField(a, "approvalAction", isApproval);
        return a;
    }

    private UserRoleAssignment activeAssignment(UUID institutionId) {
        ScopeType scopeType = institutionId == null ? ScopeType.TENANT : ScopeType.INSTITUTION;
        return UserRoleAssignment.builder()
                .id(new UserRoleAssignmentId(TENANT_ID, UUID.randomUUID()))
                .userAccountId(USER_ACCOUNT_ID)
                .roleDefinitionId(ROLE_DEFINITION_ID)
                .scopeType(scopeType)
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

    // ------------------------------------------------------------------------------- ALLOW

    @Test
    void can_allowsWhenTheActiveRoleInThatExactScopeHoldsTheAction() {
        init();
        when(actionCatalogRepository.findById(USER_CREATE)).thenReturn(Optional.of(action(USER_CREATE, false)));
        UserRoleAssignment assignment = activeAssignment(INSTITUTION_ID);
        when(userRoleAssignmentRepository.findByIdTenantIdAndUserAccountIdAndScopeTypeAndInstitutionIdAndDepartmentIdAndStatus(
                TENANT_ID, USER_ACCOUNT_ID, ScopeType.INSTITUTION, INSTITUTION_ID, null, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(assignment));
        when(roleActionRepository.existsByIdTenantIdAndRoleDefinitionIdAndActionCode(TENANT_ID, ROLE_DEFINITION_ID, USER_CREATE))
                .thenReturn(true);

        PermissionDecision decision = evaluator.can(
                new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID), USER_CREATE, RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isTrue();
        assertThat(decision.reasonCode()).isEqualTo("ALLOWED");
    }

    // -------------------------------------------------------------------------------- DENY

    @Test
    void can_deniesWhenTheActiveRoleInThatExactScopeDoesNotHoldTheAction() {
        init();
        when(actionCatalogRepository.findById(USER_CREATE)).thenReturn(Optional.of(action(USER_CREATE, false)));
        UserRoleAssignment assignment = activeAssignment(INSTITUTION_ID);
        when(userRoleAssignmentRepository.findByIdTenantIdAndUserAccountIdAndScopeTypeAndInstitutionIdAndDepartmentIdAndStatus(
                TENANT_ID, USER_ACCOUNT_ID, ScopeType.INSTITUTION, INSTITUTION_ID, null, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(assignment));
        when(roleActionRepository.existsByIdTenantIdAndRoleDefinitionIdAndActionCode(TENANT_ID, ROLE_DEFINITION_ID, USER_CREATE))
                .thenReturn(false);

        PermissionDecision decision = evaluator.can(
                new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID), USER_CREATE, RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasonCode()).isEqualTo("ACTION_NOT_GRANTED");
    }

    @Test
    void can_deniesWhenNoUserIsSupplied() {
        init();
        when(actionCatalogRepository.findById(USER_CREATE)).thenReturn(Optional.of(action(USER_CREATE, false)));

        PermissionDecision decision = evaluator.can(
                new RbacPrincipal(TENANT_ID, null), USER_CREATE, RbacScope.tenant(), RbacTarget.NONE);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasonCode()).isEqualTo("NO_PRINCIPAL");
    }

    @Test
    void can_deniesUnknownActionCode() {
        init();
        when(actionCatalogRepository.findById("NOT_A_REAL_ACTION")).thenReturn(Optional.empty());

        PermissionDecision decision = evaluator.can(
                new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID), "NOT_A_REAL_ACTION", RbacScope.tenant(), RbacTarget.NONE);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasonCode()).isEqualTo("UNKNOWN_ACTION");
    }

    @Test
    void authorize_throwsUnauthorizedExceptionOnDenial_soGlobalExceptionHandlerReturns403() {
        init();
        when(actionCatalogRepository.findById(USER_CREATE)).thenReturn(Optional.of(action(USER_CREATE, false)));
        when(userRoleAssignmentRepository.findByIdTenantIdAndUserAccountIdAndScopeTypeAndInstitutionIdAndDepartmentIdAndStatus(
                any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of());

        org.junit.jupiter.api.Assertions.assertThrows(UnauthorizedException.class, () ->
                evaluator.authorize(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID), USER_CREATE, RbacScope.tenant(), RbacTarget.NONE));
    }

    @Test
    void authorize_namesUpToTwoHighestPriorityRolesThatHoldTheActionWhenDeniedByActionNotGranted() {
        evaluator = new PermissionEvaluatorService(actionCatalogRepository, userRoleAssignmentRepository,
                roleActionRepository, roleDefinitionRepository, null, null);
        UUID collegeRoleId = UUID.randomUUID();
        UUID schoolRoleId = UUID.randomUUID();
        UUID universityRoleId = UUID.randomUUID();
        when(actionCatalogRepository.findById(USER_CREATE)).thenReturn(Optional.of(action(USER_CREATE, false)));
        when(userRoleAssignmentRepository.findByIdTenantIdAndUserAccountIdAndScopeTypeAndInstitutionIdAndDepartmentIdAndStatus(
                TENANT_ID, USER_ACCOUNT_ID, ScopeType.TENANT, null, null, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(activeAssignment(null)));
        when(roleDefinitionRepository.findById(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID)))
                .thenReturn(Optional.of(RoleDefinition.builder()
                        .id(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID)).roleCode("TEACHER").roleName("Teacher")
                        .roleOrigin(RoleOrigin.STANDARD).roleLevel(RoleLevel.SCHOOL).status(RoleDefinitionStatus.ACTIVE).build()));
        when(roleActionRepository.existsByIdTenantIdAndRoleDefinitionIdAndActionCode(TENANT_ID, ROLE_DEFINITION_ID, USER_CREATE))
                .thenReturn(false);
        when(roleActionRepository.findByIdTenantIdAndActionCode(TENANT_ID, USER_CREATE)).thenReturn(List.of(
                RoleAction.builder().id(new RoleActionId(TENANT_ID, UUID.randomUUID())).roleDefinitionId(universityRoleId).actionCode(USER_CREATE).build(),
                RoleAction.builder().id(new RoleActionId(TENANT_ID, UUID.randomUUID())).roleDefinitionId(collegeRoleId).actionCode(USER_CREATE).build(),
                RoleAction.builder().id(new RoleActionId(TENANT_ID, UUID.randomUUID())).roleDefinitionId(schoolRoleId).actionCode(USER_CREATE).build()));
        when(roleDefinitionRepository.findByIdTenantId(TENANT_ID)).thenReturn(List.of(
                RoleDefinition.builder().id(new RoleDefinitionId(TENANT_ID, universityRoleId)).roleCode("UNIVERSITY_ADMIN").roleName("University Admin")
                        .roleOrigin(RoleOrigin.STANDARD).roleLevel(RoleLevel.UNIVERSITY).status(RoleDefinitionStatus.ACTIVE).build(),
                RoleDefinition.builder().id(new RoleDefinitionId(TENANT_ID, collegeRoleId)).roleCode("COLLEGE_PRINCIPAL").roleName("College Principal")
                        .roleOrigin(RoleOrigin.STANDARD).roleLevel(RoleLevel.COLLEGE).status(RoleDefinitionStatus.ACTIVE).build(),
                RoleDefinition.builder().id(new RoleDefinitionId(TENANT_ID, schoolRoleId)).roleCode("SCHOOL_PRINCIPAL").roleName("School Principal")
                        .roleOrigin(RoleOrigin.STANDARD).roleLevel(RoleLevel.SCHOOL).status(RoleDefinitionStatus.ACTIVE).build()));

        UnauthorizedException ex = org.junit.jupiter.api.Assertions.assertThrows(UnauthorizedException.class, () ->
                evaluator.authorize(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID), USER_CREATE, RbacScope.tenant(), RbacTarget.NONE));

        assertThat(ex.getReasonCode()).isEqualTo("ACTION_NOT_GRANTED");
        assertThat(ex.getActionCode()).isEqualTo(USER_CREATE);
        // Highest organisational priority first (UNIVERSITY before COLLEGE), and never more
        // than 2 even though 3 roles hold the action - this is a short hint, not a role list.
        assertThat(ex.getHeldByRoleNames()).containsExactly("University Admin", "College Principal");
    }

    @Test
    void authorize_neverNamesRolesForALockedOrSensitiveAction_evenWhenSomeRoleHoldsIt() {
        evaluator = new PermissionEvaluatorService(actionCatalogRepository, userRoleAssignmentRepository,
                roleActionRepository, roleDefinitionRepository, null, null);
        String lockedAction = "SALARY_INDIVIDUAL_VIEW";
        when(actionCatalogRepository.findById(lockedAction)).thenReturn(Optional.of(action(lockedAction, false)));
        when(userRoleAssignmentRepository.findByIdTenantIdAndUserAccountIdAndScopeTypeAndInstitutionIdAndDepartmentIdAndStatus(
                TENANT_ID, USER_ACCOUNT_ID, ScopeType.TENANT, null, null, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(activeAssignment(null)));
        when(roleDefinitionRepository.findById(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID)))
                .thenReturn(Optional.of(RoleDefinition.builder()
                        .id(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID)).roleCode("TEACHER").roleName("Teacher")
                        .roleOrigin(RoleOrigin.STANDARD).roleLevel(RoleLevel.SCHOOL).status(RoleDefinitionStatus.ACTIVE).build()));
        when(roleActionRepository.existsByIdTenantIdAndRoleDefinitionIdAndActionCode(TENANT_ID, ROLE_DEFINITION_ID, lockedAction))
                .thenReturn(false);
        // isSensitiveAction() short-circuits on LOCKED_ACTIONS before any role lookup runs -
        // findByIdTenantIdAndActionCode is deliberately never stubbed/called here.

        UnauthorizedException ex = org.junit.jupiter.api.Assertions.assertThrows(UnauthorizedException.class, () ->
                evaluator.authorize(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID), lockedAction, RbacScope.tenant(), RbacTarget.NONE));

        assertThat(ex.getHeldByRoleNames()).isEmpty();
    }

    // ------------------------------------------------------------------------------- SCOPE

    @Test
    void can_deniesWhenPrincipalsActiveRoleIsInADifferentScopeThanRequested() {
        init();
        when(actionCatalogRepository.findById(USER_CREATE)).thenReturn(Optional.of(action(USER_CREATE, false)));
        // Principal holds an ACTIVE assignment at INSTITUTION_ID, but the request asks about
        // OTHER_INSTITUTION_ID - the exact-match lookup for the requested scope finds nothing,
        // and Addendum rules 8/9 forbid inferring access from a different, separately-scoped
        // assignment, so this must deny rather than fall back to the other institution's grant.
        when(userRoleAssignmentRepository.findByIdTenantIdAndUserAccountIdAndScopeTypeAndInstitutionIdAndDepartmentIdAndStatus(
                TENANT_ID, USER_ACCOUNT_ID, ScopeType.INSTITUTION, OTHER_INSTITUTION_ID, null, AssignmentStatus.ACTIVE))
                .thenReturn(List.of());

        PermissionDecision decision = evaluator.can(
                new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID), USER_CREATE, RbacScope.institution(OTHER_INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasonCode()).isEqualTo("NO_ACTIVE_ROLE_IN_SCOPE");
    }

    @Test
    void can_deniesAndDoesNotCombinePermissionsWhenMoreThanOneActiveAssignmentMatchesTheExactScope() {
        init();
        when(actionCatalogRepository.findById(USER_CREATE)).thenReturn(Optional.of(action(USER_CREATE, false)));
        when(userRoleAssignmentRepository.findByIdTenantIdAndUserAccountIdAndScopeTypeAndInstitutionIdAndDepartmentIdAndStatus(
                TENANT_ID, USER_ACCOUNT_ID, ScopeType.INSTITUTION, INSTITUTION_ID, null, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(activeAssignment(INSTITUTION_ID), activeAssignment(INSTITUTION_ID)));

        PermissionDecision decision = evaluator.can(
                new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID), USER_CREATE, RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasonCode()).isEqualTo("AMBIGUOUS_ROLE_ASSIGNMENT");
    }

    @Test
    void can_deniesConfidentialGrievanceActionsForGenericAdministratorEvenIfGranted() {
        evaluator = new PermissionEvaluatorService(actionCatalogRepository, userRoleAssignmentRepository,
                roleActionRepository, roleDefinitionRepository, null, null);
        when(actionCatalogRepository.findById("GRIEVANCE_CASE_VIEW"))
                .thenReturn(Optional.of(action("GRIEVANCE_CASE_VIEW", false)));
        UserRoleAssignment assignment = activeAssignment(INSTITUTION_ID);
        when(userRoleAssignmentRepository.findByIdTenantIdAndUserAccountIdAndScopeTypeAndInstitutionIdAndDepartmentIdAndStatus(
                TENANT_ID, USER_ACCOUNT_ID, ScopeType.INSTITUTION, INSTITUTION_ID, null, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(assignment));
        RoleDefinition genericAdmin = RoleDefinition.builder()
                .id(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID))
                .roleCode("COLLEGE_ADMIN").roleName("College Admin")
                .roleOrigin(RoleOrigin.STANDARD).roleLevel(RoleLevel.COLLEGE)
                .baseStandardRole("COLLEGE_ADMIN").sensitiveRole(true)
                .status(RoleDefinitionStatus.ACTIVE).build();
        when(roleDefinitionRepository.findById(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID)))
                .thenReturn(Optional.of(genericAdmin));
        PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                "GRIEVANCE_CASE_VIEW", RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasonCode()).isEqualTo("POT05_ROLE_FORBIDDEN");
    }

    @Test
    void can_allowsConfidentialGrievanceActionForActiveIccRoleWhenGranted() {
        evaluator = new PermissionEvaluatorService(actionCatalogRepository, userRoleAssignmentRepository,
                roleActionRepository, roleDefinitionRepository, null, null);
        when(actionCatalogRepository.findById("GRIEVANCE_CASE_VIEW"))
                .thenReturn(Optional.of(action("GRIEVANCE_CASE_VIEW", false)));
        UserRoleAssignment assignment = activeAssignment(INSTITUTION_ID);
        when(userRoleAssignmentRepository.findByIdTenantIdAndUserAccountIdAndScopeTypeAndInstitutionIdAndDepartmentIdAndStatus(
                TENANT_ID, USER_ACCOUNT_ID, ScopeType.INSTITUTION, INSTITUTION_ID, null, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(assignment));
        RoleDefinition icc = RoleDefinition.builder()
                .id(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID))
                .roleCode("INTERNAL_COMPLAINTS_COMMITTEE").roleName("Internal Complaints Committee")
                .roleOrigin(RoleOrigin.STANDARD).roleLevel(RoleLevel.COLLEGE)
                .baseStandardRole("INTERNAL_COMPLAINTS_COMMITTEE").sensitiveRole(true)
                .status(RoleDefinitionStatus.ACTIVE).build();
        when(roleDefinitionRepository.findById(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID)))
                .thenReturn(Optional.of(icc));
        when(roleActionRepository.existsByIdTenantIdAndRoleDefinitionIdAndActionCode(
                TENANT_ID, ROLE_DEFINITION_ID, "GRIEVANCE_CASE_VIEW")).thenReturn(true);

        PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                "GRIEVANCE_CASE_VIEW", RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isTrue();
    }

    // ---- TPA-17: Management / Governing Body Approver handle grievances in a standalone school ----

    private void configureTenantWidePost(String roleCode, boolean standard, boolean granted, UUID assignmentInstitution) {
        evaluator = new PermissionEvaluatorService(actionCatalogRepository, userRoleAssignmentRepository,
                roleActionRepository, roleDefinitionRepository, null, null);
        when(actionCatalogRepository.findById("GRIEVANCE_CASE_VIEW"))
                .thenReturn(Optional.of(action("GRIEVANCE_CASE_VIEW", false)));
        when(userRoleAssignmentRepository.findAllByIdTenantIdAndUserAccountIdAndStatusOrderByEffectiveFromAsc(
                TENANT_ID, USER_ACCOUNT_ID, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(activeAssignment(assignmentInstitution)));
        when(roleDefinitionRepository.findById(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID)))
                .thenReturn(Optional.of(RoleDefinition.builder()
                        .id(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID))
                        .roleCode(roleCode).roleName(roleCode)
                        .roleOrigin(standard ? RoleOrigin.STANDARD : RoleOrigin.CUSTOM).roleLevel(RoleLevel.SCHOOL)
                        .baseStandardRole(standard ? roleCode : null).sensitiveRole(true)
                        .status(RoleDefinitionStatus.ACTIVE).build()));
        org.mockito.Mockito.lenient().when(roleActionRepository.existsByIdTenantIdAndRoleDefinitionIdAndActionCode(
                TENANT_ID, ROLE_DEFINITION_ID, "GRIEVANCE_CASE_VIEW")).thenReturn(granted);
    }

    @Test
    void tenantWideManagementAndGoverningBodyMayHandleGrievancesWhenTheSchoolGrantedIt() {
        for (String roleCode : List.of("MANAGEMENT", "GOVERNING_BODY_APPROVER")) {
            configureTenantWidePost(roleCode, true, true, null);
            PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                    "GRIEVANCE_CASE_VIEW", RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);
            assertThat(decision.allowed()).as(roleCode).isTrue();
        }
    }

    @Test
    void managementWithoutTheGrantStillCannotSeeGrievances() {
        configureTenantWidePost("MANAGEMENT", true, false, null);
        PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                "GRIEVANCE_CASE_VIEW", RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);
        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasonCode()).isEqualTo("ACTION_NOT_GRANTED");
    }

    @Test
    void aCustomManagementRoleIsNeverTreatedAsTheFallback() {
        configureTenantWidePost("MANAGEMENT", false, true, null);
        assertThat(evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID), "GRIEVANCE_CASE_VIEW",
                RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE).reasonCode()).isEqualTo("POT05_ROLE_FORBIDDEN");
    }

    @Test
    void anInstitutionScopedManagementAssignmentIsNeverTreatedAsTheFallback() {
        configureTenantWidePost("MANAGEMENT", true, true, INSTITUTION_ID);
        assertThat(evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID), "GRIEVANCE_CASE_VIEW",
                RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE).reasonCode()).isEqualTo("POT05_ROLE_FORBIDDEN");
    }

    @Test
    void confidentialGrievanceActionsCannotBeAddedToCustomRoles() {
        assertThat(PermissionEvaluatorService.isLockedForCustomRoles("GRIEVANCE_CASE_VIEW")).isTrue();
        assertThat(PermissionEvaluatorService.isLockedForCustomRoles("GRIEVANCE_CASE_ASSIGN")).isTrue();
        assertThat(PermissionEvaluatorService.isLockedForCustomRoles("GRIEVANCE_HEARING_MANAGE")).isTrue();
        assertThat(PermissionEvaluatorService.isLockedForCustomRoles("GRIEVANCE_CASE_RESOLVE")).isTrue();
        assertThat(PermissionEvaluatorService.isLockedForCustomRoles("GRIEVANCE_EVIDENCE_VIEW")).isTrue();
        assertThat(PermissionEvaluatorService.isLockedForCustomRoles("GRIEVANCE_EVIDENCE_UPLOAD")).isTrue();
        assertThat(PermissionEvaluatorService.isLockedForCustomRoles("GRIEVANCE_CASE_SUBMIT")).isFalse();
    }

    // ------------------------------------------------------------------------------- GUARD

    @Test
    void can_deniesSelfApprovalEvenWhenTheRoleWouldOtherwiseGrantTheApprovalAction() {
        init();
        when(actionCatalogRepository.findById(GUARDIAN_CHANGE_APPROVE))
                .thenReturn(Optional.of(action(GUARDIAN_CHANGE_APPROVE, true)));

        // Addendum rule 11: self-approval must be rejected before the role lookup even runs -
        // no repository stub returning "the role holds this action" should be able to matter
        // here, which is why none of the assignment/role-action mocks are stubbed at all: if
        // the guard did not short-circuit, this test would fail with UnfinishedStubbing/NPE
        // rather than silently passing for the wrong reason.
        PermissionDecision decision = evaluator.can(
                new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                GUARDIAN_CHANGE_APPROVE,
                RbacScope.tenant(),
                RbacTarget.of(USER_ACCOUNT_ID));

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasonCode()).isEqualTo("SELF_APPROVAL_FORBIDDEN");
    }

    @Test
    void can_allowsApprovingSomeoneElsesRecordWhenRoleGrantsIt() {
        init();
        when(actionCatalogRepository.findById(GUARDIAN_CHANGE_APPROVE))
                .thenReturn(Optional.of(action(GUARDIAN_CHANGE_APPROVE, true)));
        UserRoleAssignment assignment = activeAssignment(null);
        when(userRoleAssignmentRepository.findByIdTenantIdAndUserAccountIdAndScopeTypeAndInstitutionIdAndDepartmentIdAndStatus(
                TENANT_ID, USER_ACCOUNT_ID, ScopeType.TENANT, null, null, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(assignment));
        when(roleActionRepository.existsByIdTenantIdAndRoleDefinitionIdAndActionCode(TENANT_ID, ROLE_DEFINITION_ID, GUARDIAN_CHANGE_APPROVE))
                .thenReturn(true);

        UUID someoneElse = UUID.randomUUID();
        PermissionDecision decision = evaluator.can(
                new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID), GUARDIAN_CHANGE_APPROVE, RbacScope.tenant(), RbacTarget.of(someoneElse));

        assertThat(decision.allowed()).isTrue();
    }

    @Test
    void can_allowsFinanceDirectorOnlyForDesignatedConcessionApprovalAcrossInstitutionScope() {
        evaluator = new PermissionEvaluatorService(actionCatalogRepository, userRoleAssignmentRepository,
                roleActionRepository, roleDefinitionRepository, null, null);
        when(actionCatalogRepository.findById("CONCESSION_APPROVE"))
                .thenReturn(Optional.of(action("CONCESSION_APPROVE", true)));
        UserRoleAssignment assignment = activeAssignment(null);
        when(userRoleAssignmentRepository.findAllByIdTenantIdAndUserAccountIdAndStatusOrderByEffectiveFromAsc(
                TENANT_ID, USER_ACCOUNT_ID, AssignmentStatus.ACTIVE)).thenReturn(List.of(assignment));
        RoleDefinition financeDirector = RoleDefinition.builder()
                .id(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID))
                .roleCode("FINANCE_DIRECTOR")
                .roleName("Finance Director")
                .roleOrigin(RoleOrigin.STANDARD)
                .roleLevel(RoleLevel.UNIVERSITY)
                .status(RoleDefinitionStatus.ACTIVE)
                .build();
        when(roleDefinitionRepository.findById(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID)))
                .thenReturn(Optional.of(financeDirector));
        when(roleActionRepository.existsByIdTenantIdAndRoleDefinitionIdAndActionCode(
                TENANT_ID, ROLE_DEFINITION_ID, "CONCESSION_APPROVE")).thenReturn(true);

        PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                "CONCESSION_APPROVE", RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isTrue();
    }

    @Test
    void canDoesNotGiveFinanceDirectorGeneralTopPostCoverage() {
        evaluator = new PermissionEvaluatorService(actionCatalogRepository, userRoleAssignmentRepository,
                roleActionRepository, roleDefinitionRepository, null, null);
        when(actionCatalogRepository.findById(USER_CREATE)).thenReturn(Optional.of(action(USER_CREATE, false)));
        UserRoleAssignment assignment = activeAssignment(null);
        when(userRoleAssignmentRepository.findAllByIdTenantIdAndUserAccountIdAndStatusOrderByEffectiveFromAsc(
                TENANT_ID, USER_ACCOUNT_ID, AssignmentStatus.ACTIVE)).thenReturn(List.of(assignment));
        RoleDefinition financeDirector = RoleDefinition.builder()
                .id(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID))
                .roleCode("FINANCE_DIRECTOR")
                .roleName("Finance Director")
                .roleOrigin(RoleOrigin.STANDARD)
                .roleLevel(RoleLevel.UNIVERSITY)
                .status(RoleDefinitionStatus.ACTIVE)
                .build();
        when(roleDefinitionRepository.findById(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID)))
                .thenReturn(Optional.of(financeDirector));

        PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                USER_CREATE, RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasonCode()).isEqualTo("NO_ACTIVE_ROLE_IN_SCOPE");
    }

    // TPA-06: School Admin / College Admin set up at tenant creation (TENANT scope) own the standalone institution.

    private void configureOwnerAdmin(String roleCode, String actionCode, boolean assignedAtTenant) {
        evaluator = new PermissionEvaluatorService(actionCatalogRepository, userRoleAssignmentRepository,
                roleActionRepository, roleDefinitionRepository, null, null);
        when(actionCatalogRepository.findById(actionCode)).thenReturn(Optional.of(action(actionCode, false)));
        when(userRoleAssignmentRepository.findAllByIdTenantIdAndUserAccountIdAndStatusOrderByEffectiveFromAsc(
                TENANT_ID, USER_ACCOUNT_ID, AssignmentStatus.ACTIVE))
                .thenReturn(List.of(activeAssignment(assignedAtTenant ? null : INSTITUTION_ID)));
        when(roleDefinitionRepository.findById(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID)))
                .thenReturn(Optional.of(RoleDefinition.builder()
                        .id(new RoleDefinitionId(TENANT_ID, ROLE_DEFINITION_ID))
                        .roleCode(roleCode).roleName(roleCode).roleOrigin(RoleOrigin.STANDARD)
                        .roleLevel(roleCode.startsWith("SCHOOL") ? RoleLevel.SCHOOL : RoleLevel.COLLEGE)
                        .status(RoleDefinitionStatus.ACTIVE).build()));
    }

    // USER_CREATE is now a top-post gained action (F4), so these use an ordinary role-granted action.
    private static final String ROLE_GRANTED_ACTION = "SECTION_CREATE";

    @Test
    void ownerAdminAtTenantScopeActsAtInstitutionScopeWhenTheRoleHoldsTheAction() {
        for (String roleCode : List.of("SCHOOL_ADMIN", "COLLEGE_ADMIN")) {
            configureOwnerAdmin(roleCode, ROLE_GRANTED_ACTION, true);
            when(roleActionRepository.existsByIdTenantIdAndRoleDefinitionIdAndActionCode(
                    TENANT_ID, ROLE_DEFINITION_ID, ROLE_GRANTED_ACTION)).thenReturn(true);

            PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                    ROLE_GRANTED_ACTION, RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

            assertThat(decision.allowed()).as(roleCode).isTrue();
        }
    }

    @Test
    void ownerAdminAtTenantScopeStillNeedsTheActionToBeGranted() {
        configureOwnerAdmin("SCHOOL_ADMIN", ROLE_GRANTED_ACTION, true);
        when(roleActionRepository.existsByIdTenantIdAndRoleDefinitionIdAndActionCode(
                TENANT_ID, ROLE_DEFINITION_ID, ROLE_GRANTED_ACTION)).thenReturn(false);

        PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                ROLE_GRANTED_ACTION, RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasonCode()).isEqualTo("ACTION_NOT_GRANTED");
    }

    @Test
    void ownerAdminCannotUsePersonalStudentOrParentActions() {
        configureOwnerAdmin("SCHOOL_ADMIN", "FEE_PAY_ONLINE", true);

        PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                "FEE_PAY_ONLINE", RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasonCode()).isEqualTo("TOP_POST_PERSONAL_FORBIDDEN");
    }

    @Test
    void anAdminAssignedToOneInstitutionDoesNotGetTenantWideCoverage() {
        configureOwnerAdmin("SCHOOL_ADMIN", USER_CREATE, false);

        PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                USER_CREATE, RbacScope.tenant(), RbacTarget.NONE);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasonCode()).isEqualTo("NO_ACTIVE_ROLE_IN_SCOPE");
    }

    @Test
    void idCardIssueIsAllowedOnlyWhenTheActiveRoleHasTheSpecificAction() {
        configureGrantedAction("ID_CARD_ISSUE", false, "RECORDS_OFFICER", false);
        PermissionDecision allowed = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                "ID_CARD_ISSUE", RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);
        assertThat(allowed.allowed()).isTrue();
    }

    @Test
    void idCardReplacementApprovalRejectsSelfApproval() {
        init();
        when(actionCatalogRepository.findById("ID_CARD_REPLACE"))
                .thenReturn(Optional.of(action("ID_CARD_REPLACE", true)));
        PermissionDecision denied = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                "ID_CARD_REPLACE", RbacScope.institution(INSTITUTION_ID), RbacTarget.of(USER_ACCOUNT_ID));
        assertThat(denied.allowed()).isFalse();
        assertThat(denied.reasonCode()).isEqualTo("SELF_APPROVAL_FORBIDDEN");
    }

    @Test
    void certificateRequestUsesItsOwnStudentAction() {
        configureGrantedAction("CERTIFICATE_REQUEST", false, "STUDENT_COLLEGE", false);
        PermissionDecision allowed = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                "CERTIFICATE_REQUEST", RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);
        assertThat(allowed.allowed()).isTrue();
    }

    @Test
    void certificateApprovalRejectsTheApplicantAsApprover() {
        init();
        when(actionCatalogRepository.findById("CERTIFICATE_APPROVE"))
                .thenReturn(Optional.of(action("CERTIFICATE_APPROVE", true)));
        PermissionDecision denied = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                "CERTIFICATE_APPROVE", RbacScope.institution(INSTITUTION_ID), RbacTarget.of(USER_ACCOUNT_ID));
        assertThat(denied.allowed()).isFalse();
        assertThat(denied.reasonCode()).isEqualTo("SELF_APPROVAL_FORBIDDEN");
    }

    @Test
    void disciplinaryIncidentAccessUsesItsDedicatedDepartmentAction() {
        configureGrantedAction("DISCIPLINARY_INCIDENT_VIEW", false, "HEAD_OF_DEPARTMENT", true);
        PermissionDecision allowed = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                "DISCIPLINARY_INCIDENT_VIEW",
                RbacScope.department(INSTITUTION_ID, DEPARTMENT_ID), RbacTarget.NONE);
        assertThat(allowed.allowed()).isTrue();
    }

    // ---- TPA-01..TPA-03: the owner runs everything until a job is handed over -----------------

    private static final String FEE_STRUCTURE_CREATE = "FEE_STRUCTURE_CREATE";
    private static final UUID ACCOUNTANT_ROLE_ID = UUID.randomUUID();

    private TenantStepInRepository stepInRepository;

    /** Owner is School Admin at tenant scope who does NOT hold the fee action in the grant list. */
    private void configureOwnerWithoutFeeGrant(String actionCode) {
        configureOwnerAdmin("SCHOOL_ADMIN", actionCode, true);
        stepInRepository = org.mockito.Mockito.mock(TenantStepInRepository.class);
        evaluator = new PermissionEvaluatorService(actionCatalogRepository, userRoleAssignmentRepository,
                roleActionRepository, roleDefinitionRepository, stepInRepository, null);
    }

    /** An Accountant role holds the action as "only this person" and one other person holds the role. */
    private void handOverToAnAccountant(String actionCode) {
        when(roleActionRepository.findByIdTenantIdAndActionCode(TENANT_ID, actionCode)).thenReturn(List.of(
                RoleAction.builder().id(new RoleActionId(TENANT_ID, UUID.randomUUID()))
                        .roleDefinitionId(ACCOUNTANT_ROLE_ID).actionCode(actionCode).accessMode("HANDED_OVER").build()));
        when(roleDefinitionRepository.findById(new RoleDefinitionId(TENANT_ID, ACCOUNTANT_ROLE_ID)))
                .thenReturn(Optional.of(RoleDefinition.builder()
                        .id(new RoleDefinitionId(TENANT_ID, ACCOUNTANT_ROLE_ID))
                        .roleCode("SCHOOL_ACCOUNTANT").roleName("Accountant").roleOrigin(RoleOrigin.STANDARD)
                        .roleLevel(RoleLevel.SCHOOL).status(RoleDefinitionStatus.ACTIVE).build()));
        when(userRoleAssignmentRepository.findByIdTenantIdAndRoleDefinitionIdAndStatus(
                TENANT_ID, ACCOUNTANT_ROLE_ID, AssignmentStatus.ACTIVE)).thenReturn(List.of(
                UserRoleAssignment.builder().id(new UserRoleAssignmentId(TENANT_ID, UUID.randomUUID()))
                        .userAccountId(UUID.randomUUID()).roleDefinitionId(ACCOUNTANT_ROLE_ID)
                        .scopeType(ScopeType.TENANT).effectiveFrom(Instant.now().minusSeconds(60))
                        .status(AssignmentStatus.ACTIVE).build()));
    }

    @Test
    void ownerCanBuildAFeeStructureDirectlyWhenNobodyHasBeenGivenFees() {
        configureOwnerWithoutFeeGrant(FEE_STRUCTURE_CREATE);

        PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                FEE_STRUCTURE_CREATE, RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isTrue();
    }

    @Test
    void afterFeesAreHandedToAnAccountantTheOwnerMustStepIn() {
        configureOwnerWithoutFeeGrant(FEE_STRUCTURE_CREATE);
        handOverToAnAccountant(FEE_STRUCTURE_CREATE);

        PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                FEE_STRUCTURE_CREATE, RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasonCode()).isEqualTo("STEP_IN_REQUIRED");
        assertThat(decision.message()).contains("Step in");
    }

    @Test
    void anActiveStepInLetsTheOwnerActAgainAndAnExpiredOneDoesNot() {
        configureOwnerWithoutFeeGrant(FEE_STRUCTURE_CREATE);
        handOverToAnAccountant(FEE_STRUCTURE_CREATE);
        when(stepInRepository.findByIdTenantIdAndActorUserIdAndActionCodeAndExpiresAtAfter(
                org.mockito.ArgumentMatchers.eq(TENANT_ID), org.mockito.ArgumentMatchers.eq(USER_ACCOUNT_ID),
                org.mockito.ArgumentMatchers.eq(FEE_STRUCTURE_CREATE), any(Instant.class)))
                .thenReturn(List.of(TenantStepIn.builder().actionCode(FEE_STRUCTURE_CREATE)
                        .expiresAt(Instant.now().plusSeconds(600)).build()));

        PermissionDecision withStepIn = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                FEE_STRUCTURE_CREATE, RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);
        assertThat(withStepIn.allowed()).isTrue();

        when(stepInRepository.findByIdTenantIdAndActorUserIdAndActionCodeAndExpiresAtAfter(
                org.mockito.ArgumentMatchers.eq(TENANT_ID), org.mockito.ArgumentMatchers.eq(USER_ACCOUNT_ID),
                org.mockito.ArgumentMatchers.eq(FEE_STRUCTURE_CREATE), any(Instant.class))).thenReturn(List.of());
        PermissionDecision afterExpiry = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                FEE_STRUCTURE_CREATE, RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);
        assertThat(afterExpiry.allowed()).isFalse();
    }

    @Test
    void markingAttendanceIsStepInOnlyEvenWhenNobodyHoldsIt() {
        configureOwnerWithoutFeeGrant("ATTENDANCE_MARK");

        PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                "ATTENDANCE_MARK", RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isFalse();
        assertThat(decision.reasonCode()).isEqualTo("STEP_IN_REQUIRED");
    }

    @Test
    void schoolAdminWithTheFeeGrantCanCreateFeeStructureForItsInstitution() {
        configureGrantedAction(FEE_STRUCTURE_CREATE, false, "SCHOOL_ADMIN", false);

        PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                FEE_STRUCTURE_CREATE, RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isTrue();
    }

    @Test
    void schoolAdminWithTheLocationGrantCanManageAttendanceLocationForItsInstitution() {
        String actionCode = "STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE";
        configureGrantedAction(actionCode, false, "SCHOOL_ADMIN", false);

        PermissionDecision decision = evaluator.can(new RbacPrincipal(TENANT_ID, USER_ACCOUNT_ID),
                actionCode, RbacScope.institution(INSTITUTION_ID), RbacTarget.NONE);

        assertThat(decision.allowed()).isTrue();
    }

}
