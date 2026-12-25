package com.edu360.api.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RoleDefinitionRepository;
import com.edu360.api.rbac.UserRoleAssignmentRepository;
import com.edu360.api.rolldown.RoleRolldownDefaultRepository;
import com.edu360.api.rolldown.RoleRolldownOverrideRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Retest 22 Dec, school marks (MARKS_SCHOOL): step 1 is named to the class teacher of the section, so another
 * class's teacher who also holds CLASS_TEACHER cannot review it; step 2 goes to whoever holds SCHOOL_PRINCIPAL.
 */
class SchoolMarksApprovalRoutingTest {
    private static final UUID TENANT = UUID.randomUUID();
    private final UUID classTeacher = UUID.randomUUID();
    private final UUID otherClassTeacher = UUID.randomUUID();

    private ApprovalRouting routing() {
        DelegationRepository delegations = mock(DelegationRepository.class);
        lenient().when(delegations.findByIdTenantIdAndDelegateUserId(any(), any())).thenReturn(List.of());
        return new ApprovalRouting(delegations, mock(PermissionEvaluatorService.class),
                mock(RoleDefinitionRepository.class), mock(UserRoleAssignmentRepository.class),
                mock(RoleRolldownOverrideRepository.class), mock(RoleRolldownDefaultRepository.class),
                mock(InstitutionRepository.class));
    }

    private static ApprovalRequest request() {
        UUID user = UUID.randomUUID();
        return ApprovalRequest.builder()
                .id(new ApprovalRequestId(TENANT, UUID.randomUUID()))
                .processCode(ApprovalInboxService.SCHOOL_MARKS_PROCESS)
                .subjectType("EXAM_PAPER_SUBMISSION")
                .subjectId(UUID.randomUUID())
                .requestedByUserId(user)
                .requesterActiveRole("SUBJECT_TEACHER")
                .status("PENDING").currentStepNo((short) 1)
                .createdBy(user).updatedBy(user)
                .build();
    }

    private static ApprovalStep step(ApprovalRequest request, short no, String role, UUID named) {
        return ApprovalStep.builder()
                .id(new ApprovalStepId(TENANT, UUID.randomUUID()))
                .approvalRequestId(request.getId().getApprovalRequestId())
                .stepNo(no).approverRoleCode(role).approverUserId(named)
                .decision("PENDING")
                .build();
    }

    @Test
    void onlyTheNamedClassTeacherReviewsStepOne() {
        ApprovalRequest request = request();
        ApprovalStep step = step(request, (short) 1, "CLASS_TEACHER", classTeacher);
        ApprovalRouting routing = routing();

        assertThat(routing.route(TENANT, classTeacher, "CLASS_TEACHER", request, step))
                .contains(new ApprovalRouting.Route(ApprovalRouting.Via.USER, null, null, null));
        assertThat(routing.route(TENANT, otherClassTeacher, "CLASS_TEACHER", request, step)).isEmpty();
    }

    @Test
    void theSchoolPrincipalApprovesStepTwoByRole() {
        ApprovalRequest request = request();
        ApprovalStep step = step(request, (short) 2, "SCHOOL_PRINCIPAL", null);

        assertThat(routing().route(TENANT, UUID.randomUUID(), "SCHOOL_PRINCIPAL", request, step))
                .contains(new ApprovalRouting.Route(ApprovalRouting.Via.ROLE, null, null, null));
    }

    @Test
    void eachStepChecksItsOwnAction() {
        ApprovalRequest request = request();
        assertThat(ApprovalInboxService.resolveApprovalAction(request, step(request, (short) 1, "CLASS_TEACHER", classTeacher)))
                .isEqualTo("MARKS_REVIEW_CLASS_TEACHER");
        assertThat(ApprovalInboxService.resolveApprovalAction(request, step(request, (short) 2, "SCHOOL_PRINCIPAL", null)))
                .isEqualTo("MARKS_APPROVE_PRINCIPAL");
        assertThat(ApprovalInboxService.resolveApprovalAction(request)).isEqualTo("MARKS_APPROVE_PRINCIPAL");
    }
}
