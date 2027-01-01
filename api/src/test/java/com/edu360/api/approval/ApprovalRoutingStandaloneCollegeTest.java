package com.edu360.api.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RoleDefinitionRepository;
import com.edu360.api.rbac.UserRoleAssignmentRepository;
import com.edu360.api.rolldown.RoleRolldownDefault;
import com.edu360.api.rolldown.RoleRolldownDefaultRepository;
import com.edu360.api.rolldown.RoleRolldownOverrideRepository;
import com.edu360.api.tenant.StandaloneCollegePolicy;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/** Standalone college (TPA-16): no PO-T04 concession rewrite, and roll-down uses the STANDALONE_COLLEGE context. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ApprovalRoutingStandaloneCollegeTest {
    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();

    @Mock private DelegationRepository delegations;
    @Mock private PermissionEvaluatorService permissions;
    @Mock private RoleDefinitionRepository roleDefinitions;
    @Mock private UserRoleAssignmentRepository assignments;
    @Mock private RoleRolldownOverrideRepository overrides;
    @Mock private RoleRolldownDefaultRepository defaults;
    @Mock private InstitutionRepository institutions;
    @Mock private StandaloneCollegePolicy collegePolicy;

    private ApprovalRouting routing;

    @BeforeEach
    void setUp() {
        routing = new ApprovalRouting(delegations, permissions, roleDefinitions, assignments,
                overrides, defaults, institutions);
        routing.setStandaloneCollegePolicy(collegePolicy);
        when(collegePolicy.isStandaloneCollege(TENANT)).thenReturn(true);
        when(delegations.findByIdTenantIdAndDelegateUserId(TENANT, USER)).thenReturn(List.of());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONCESSION", "SCHOLARSHIP_LIST", "LATE_FEE_WAIVER"})
    void collegeMoneyStepIsNotRewrittenToManagement(String process) {
        ApprovalRequest request = request(process);
        ApprovalStep step = step(request, "PRINCIPAL_COLLEGE");

        assertThat(routing.route(TENANT, USER, "PRINCIPAL_COLLEGE", request, step))
                .contains(new ApprovalRouting.Route(ApprovalRouting.Via.ROLE, null, null, null));
        // The rewrite would have looked up a Management holder first; the ladder step is used as written.
        verify(roleDefinitions, never()).findByIdTenantIdAndRoleCode(TENANT, "MANAGEMENT");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONCESSION", "LATE_FEE_WAIVER"})
    void otherTenantsKeepThePoT04Rewrite(String process) {
        when(collegePolicy.isStandaloneCollege(TENANT)).thenReturn(false);
        when(roleDefinitions.findByIdTenantIdAndRoleCode(any(), any())).thenReturn(Optional.empty());
        when(overrides.findByIdTenantIdAndStatus(TENANT, "ACTIVE")).thenReturn(List.of());
        ApprovalRequest request = request(process);
        routing.route(TENANT, USER, "PRINCIPAL_COLLEGE", request, step(request, "PRINCIPAL_COLLEGE"));
        verify(roleDefinitions, org.mockito.Mockito.atLeastOnce()).findByIdTenantIdAndRoleCode(TENANT, "MANAGEMENT");
    }

    @Test
    void rollDownUsesTheStandaloneCollegeContext() {
        when(overrides.findByIdTenantIdAndStatus(TENANT, "ACTIVE")).thenReturn(List.of());
        when(defaults.findByContextOrderByMissingRoleCodeAscPreferenceAsc("STANDALONE_COLLEGE"))
                .thenReturn(List.of(new RoleRolldownDefault(1, "VICE_PRINCIPAL_COLLEGE", "STANDALONE_COLLEGE",
                        "APPROVE", (short) 1, "PRINCIPAL_COLLEGE", "standalone college")));

        assertThat(routing.standIn(TENANT, request("EXAM_TIMETABLE"), "VICE_PRINCIPAL_COLLEGE"))
                .contains("PRINCIPAL_COLLEGE");
    }

    private static ApprovalRequest request(String process) {
        return ApprovalRequest.builder()
                .id(new ApprovalRequestId(TENANT, UUID.randomUUID()))
                .processCode(process)
                .subjectType(process)
                .subjectId(UUID.randomUUID())
                .requestedByUserId(UUID.randomUUID())
                .requesterActiveRole("COLLEGE_ACCOUNTANT")
                .status("PENDING").currentStepNo((short) 1)
                .createdBy(USER).updatedBy(USER)
                .build();
    }

    private static ApprovalStep step(ApprovalRequest request, String role) {
        return ApprovalStep.builder()
                .id(new ApprovalStepId(TENANT, UUID.randomUUID()))
                .approvalRequestId(request.getId().getApprovalRequestId())
                .stepNo((short) 1)
                .approverRoleCode(role)
                .createdBy(USER).updatedBy(USER)
                .build();
    }
}
