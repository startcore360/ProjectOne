package com.edu360.api.approval;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.edu360.api.approval.dto.DecideApprovalRequestDto;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.SelfApprovalForbiddenException;
import com.edu360.api.guardian.StudentGuardianLinkRepository;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.institution.LeaveApproverSettingRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.tenant.TenantContext;

class ApprovalInboxSelfApprovalTest {

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    void attendanceCorrectionRequesterCannotApproveTheirOwnRequestEvenAsHod() {
        UUID tenantId=UUID.randomUUID();
        UUID institutionId=UUID.randomUUID();
        UUID userId=UUID.randomUUID();
        UUID requestId=UUID.randomUUID();

        ApprovalRequestRepository requests=mock(ApprovalRequestRepository.class);
        ApprovalStepRepository steps=mock(ApprovalStepRepository.class);
        ApprovalRequest request=mock(ApprovalRequest.class);
        when(requests.findByIdTenantIdAndIdApprovalRequestId(tenantId,requestId)).thenReturn(Optional.of(request));
        when(request.getInstitutionId()).thenReturn(institutionId);
        when(request.getStatus()).thenReturn("PENDING");
        when(request.getRequestedByUserId()).thenReturn(userId);
        when(request.getSubjectType()).thenReturn("ATTENDANCE_CORRECTION_REQUEST");
        when(request.getProcessCode()).thenReturn("ATTENDANCE_CORRECTION_COLLEGE");

        ApprovalInboxService service=new ApprovalInboxService(
                requests,steps,mock(AuditLogService.class),mock(StudentGuardianLinkRepository.class),
                mock(InstitutionRepository.class),mock(com.edu360.api.academic.PromotionRunRepository.class),
                mock(PermissionEvaluatorService.class),mock(ApprovalRouting.class),
                mock(LeaveApproverSettingRepository.class),mock(ApprovalScopeResolver.class));
        TenantContext.set(tenantId,null,null,"ALL",Set.of(),"HOD",null);

        assertThatThrownBy(()->service.decideApproval(tenantId,requestId,
                new DecideApprovalRequestDto((short)1,"APPROVED",null,null),userId))
                .isInstanceOf(SelfApprovalForbiddenException.class);
    }
}
