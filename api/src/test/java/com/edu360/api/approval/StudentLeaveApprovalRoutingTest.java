package com.edu360.api.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RoleDefinitionRepository;
import com.edu360.api.rbac.UserRoleAssignmentRepository;
import com.edu360.api.rolldown.RoleRolldownDefaultRepository;
import com.edu360.api.rolldown.RoleRolldownOverrideRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/** Student leave (migration 164): named mentor / HOD / class teacher steps are exclusive; each step has its action. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StudentLeaveApprovalRoutingTest {
    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID NAMED = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    @Mock private DelegationRepository delegations;
    @Mock private PermissionEvaluatorService permissions;
    @Mock private RoleDefinitionRepository roleDefinitions;
    @Mock private UserRoleAssignmentRepository assignments;
    @Mock private RoleRolldownOverrideRepository overrides;
    @Mock private RoleRolldownDefaultRepository defaults;
    @Mock private InstitutionRepository institutions;

    private ApprovalRouting routing;

    @BeforeEach
    void setUp() {
        routing = new ApprovalRouting(delegations, permissions, roleDefinitions, assignments, overrides, defaults, institutions);
        when(delegations.findByIdTenantIdAndDelegateUserId(any(), any())).thenReturn(List.of());
        when(roleDefinitions.findByIdTenantIdAndRoleCode(any(), any())).thenReturn(Optional.empty());
        when(overrides.findByIdTenantIdAndStatus(any(), any())).thenReturn(List.of());
    }

    @Test
    void onlyTheNamedMentorMayDecideTheMentorStep() {
        ApprovalRequest request = request("STUDENT_LEAVE_COLLEGE");
        ApprovalStep step = step(request, "MENTOR", NAMED);
        assertThat(routing.route(TENANT, NAMED, "ASSISTANT_PROFESSOR", request, step))
                .contains(new ApprovalRouting.Route(ApprovalRouting.Via.USER, null, null, null));
        // Another professor (another section's mentor) is not an approver of this step.
        assertThat(routing.route(TENANT, OTHER, "ASSISTANT_PROFESSOR", request, step)).isEmpty();
    }

    @Test
    void anotherHodIsNotTheApproverOfANamedHodStep() {
        ApprovalRequest request = request("STUDENT_LEAVE_COLLEGE");
        ApprovalStep step = step(request, "HEAD_OF_DEPARTMENT", NAMED);
        assertThat(routing.route(TENANT, OTHER, "HEAD_OF_DEPARTMENT", request, step)).isEmpty();
        assertThat(routing.route(TENANT, NAMED, "HEAD_OF_DEPARTMENT", request, step)).isPresent();
    }

    @Test
    void anotherClassTeacherIsNotTheApprover() {
        ApprovalRequest request = request("STUDENT_LEAVE_SCHOOL");
        ApprovalStep step = step(request, "CLASS_TEACHER", NAMED);
        assertThat(routing.route(TENANT, OTHER, "CLASS_TEACHER", request, step)).isEmpty();
        assertThat(routing.route(TENANT, NAMED, "SUBJECT_TEACHER", request, step)).isPresent();
    }

    @Test
    void principalStepIsByRole() {
        ApprovalRequest request = request("STUDENT_LEAVE_SCHOOL");
        ApprovalStep step = step(request, "SCHOOL_PRINCIPAL", null);
        assertThat(routing.route(TENANT, OTHER, "SCHOOL_PRINCIPAL", request, step))
                .contains(new ApprovalRouting.Route(ApprovalRouting.Via.ROLE, null, null, null));
    }

    @Test
    void eachStepResolvesToItsOwnAction() {
        ApprovalRequest college = request("STUDENT_LEAVE_COLLEGE");
        ApprovalRequest school = request("STUDENT_LEAVE_SCHOOL");
        assertThat(ApprovalInboxService.resolveApprovalAction(college, step(college, "MENTOR", NAMED)))
                .isEqualTo("STUDENT_LEAVE_APPROVE_MENTOR");
        assertThat(ApprovalInboxService.resolveApprovalAction(college, step(college, "HEAD_OF_DEPARTMENT", NAMED)))
                .isEqualTo("STUDENT_LEAVE_APPROVE_HOD");
        assertThat(ApprovalInboxService.resolveApprovalAction(college, step(college, "PRINCIPAL_COLLEGE", null)))
                .isEqualTo("STUDENT_LEAVE_APPROVE_PRINCIPAL");
        assertThat(ApprovalInboxService.resolveApprovalAction(school, step(school, "CLASS_TEACHER", NAMED)))
                .isEqualTo("STUDENT_LEAVE_APPROVE_CT");
        assertThat(ApprovalInboxService.resolveApprovalAction(school, step(school, "SCHOOL_PRINCIPAL", null)))
                .isEqualTo("STUDENT_LEAVE_APPROVE_PRINCIPAL");
        assertThat(ApprovalInboxService.resolveApprovalAction(school, step(school, "COLLEGE_ADMIN", null))).isNull();
        assertThat(ApprovalInboxService.resolveApprovalAction(college)).isEqualTo("STUDENT_LEAVE_APPROVE_PRINCIPAL");
        assertThat(ApprovalNotifier.label("STUDENT_LEAVE_COLLEGE")).isEqualTo("student leave request");
    }

    private static ApprovalRequest request(String process) {
        return ApprovalRequest.builder()
                .id(new ApprovalRequestId(TENANT, UUID.randomUUID()))
                .institutionId(UUID.randomUUID())
                .processCode(process).subjectType("LEAVE_REQUEST").subjectId(UUID.randomUUID())
                .requestedByUserId(UUID.randomUUID()).requesterActiveRole("PARENT_COLLEGE")
                .status("PENDING").currentStepNo((short) 1)
                .createdBy(NAMED).updatedBy(NAMED).build();
    }

    private static ApprovalStep step(ApprovalRequest request, String role, UUID user) {
        return ApprovalStep.builder()
                .id(new ApprovalStepId(TENANT, UUID.randomUUID()))
                .approvalRequestId(request.getId().getApprovalRequestId())
                .stepNo((short) 1).approverRoleCode(role).approverUserId(user)
                .createdBy(NAMED).updatedBy(NAMED).build();
    }
}
