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

    private static final String SESSION_SQL = "SELECT marked_by_user_id, submitted_at, held_status, academic_year";

    private AttendanceCorrectionService serviceWith(JdbcTemplate jdbc) {
        return new AttendanceCorrectionService(jdbc, mock(PermissionEvaluatorService.class),
                mock(ApprovalRequestRepository.class), mock(ApprovalStepRepository.class));
    }

    @Test
    void fn22SessionCancelNeedsAReason() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        UUID tenant=UUID.randomUUID();
        assertThatThrownBy(()->serviceWith(jdbc).requestSessionCancel(tenant,new TenantPrincipal(tenant,UUID.randomUUID(),null,"Teacher",false),
                UUID.randomUUID(),UUID.randomUUID()," "))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Explain why");
    }

    @Test
    void fn22OnlyTheMarkingTeacherCanAskAndNotForAnAlreadyCancelledSession() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        UUID tenant=UUID.randomUUID(),me=UUID.randomUUID(),institution=UUID.randomUUID(),session=UUID.randomUUID();
        TenantPrincipal actor=new TenantPrincipal(tenant,me,null,"Teacher",false);
        org.mockito.Mockito.when(jdbc.queryForMap(org.mockito.ArgumentMatchers.contains(SESSION_SQL),
                org.mockito.ArgumentMatchers.any(Object[].class))).thenReturn(java.util.Map.of(
                "marked_by_user_id",UUID.randomUUID(),"submitted_at",java.time.OffsetDateTime.now(),"held_status","HELD","academic_year",(short)2026));
        assertThatThrownBy(()->serviceWith(jdbc).requestSessionCancel(tenant,actor,institution,session,"Sunday"))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Only the teacher who marked");

        org.mockito.Mockito.when(jdbc.queryForMap(org.mockito.ArgumentMatchers.contains(SESSION_SQL),
                org.mockito.ArgumentMatchers.any(Object[].class))).thenReturn(java.util.Map.of(
                "marked_by_user_id",me,"submitted_at",java.time.OffsetDateTime.now(),"held_status","NOT_HELD","academic_year",(short)2026));
        assertThatThrownBy(()->serviceWith(jdbc).requestSessionCancel(tenant,actor,institution,session,"Sunday"))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("already marked as not held");
    }
}
