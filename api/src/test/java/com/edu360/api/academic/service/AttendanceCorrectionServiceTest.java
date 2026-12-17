package com.edu360.api.academic.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;

class AttendanceCorrectionServiceTest {
    @Test
    void missingCorrectionStatusIsRejectedBeforeAnyRecordLookup() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        AttendanceCorrectionService service=new AttendanceCorrectionService(jdbc,
                mock(PermissionEvaluatorService.class),mock(ApprovalRequestRepository.class),
                mock(ApprovalStepRepository.class));
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();

        assertThatThrownBy(()->service.request(tenant,new TenantPrincipal(tenant,user,null,"Teacher",false),
                institution,UUID.randomUUID(),UUID.randomUUID(),null,"Reason required"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("valid attendance status");

        verify(jdbc,never()).queryForMap(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.<Object[]>any());
    }

    @Test
    void correctionReasonIsRequiredBeforeAnyRecordLookup() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        AttendanceCorrectionService service=new AttendanceCorrectionService(jdbc,
                mock(PermissionEvaluatorService.class),mock(ApprovalRequestRepository.class),
                mock(ApprovalStepRepository.class));
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();

        assertThatThrownBy(()->service.request(tenant,new TenantPrincipal(tenant,user,null,"Teacher",false),
                institution,UUID.randomUUID(),UUID.randomUUID(),"ABSENT","  "))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Explain why");

        verify(jdbc,never()).queryForMap(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.<Object[]>any());
    }
}
