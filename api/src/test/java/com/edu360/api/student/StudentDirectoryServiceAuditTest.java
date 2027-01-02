package com.edu360.api.student;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.governance.service.NoDuesVerificationService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

class StudentDirectoryServiceAuditTest {
    @Test
    void sensitiveStudentNoteAndLegalHoldViewsAreAuditedWithoutRecordingBodies() {
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        JdbcTemplate underlying = mock(JdbcTemplate.class);
        when(jdbc.getJdbcTemplate()).thenReturn(underlying);
        UUID tenant = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID institutionId = UUID.randomUUID();
        TenantPrincipal actor = new TenantPrincipal(tenant,actorId,UserType.STAFF,"Staff",false);
        when(underlying.queryForMap(anyString(),any(Object[].class)))
                .thenReturn(Map.of("institution_id",institutionId));
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        when(permissions.can(any(),anyString(),any(),any())).thenReturn(PermissionDecision.allow());
        when(jdbc.queryForMap(anyString(),anyMap())).thenReturn(Map.of("institution_id",institutionId));
        when(jdbc.queryForList(anyString(),anyMap())).thenReturn(List.of(
                Map.of("note_type","DISCIPLINE","body","Sensitive note body","added_by_user_id",actorId)),
                List.of());

        AuditLogService audit = mock(AuditLogService.class);
        StudentDirectoryService service = new StudentDirectoryService(jdbc,permissions,mock(ObjectMapper.class),
                mock(NoDuesVerificationService.class),mock(ApprovalRequestRepository.class),
                mock(ApprovalStepRepository.class),audit);

        service.notes(tenant,actor,studentId);
        service.legalHolds(tenant,actor,studentId);

        ArgumentCaptor<AuditEntry> entries = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit,times(2)).record(entries.capture());
        List<String> actions = entries.getAllValues().stream().map(AuditEntry::actionCode).toList();
        org.assertj.core.api.Assertions.assertThat(actions)
                .containsExactly("NOTE_VIEW_DISCIPLINE","STUDENT_SEARCH");
        org.assertj.core.api.Assertions.assertThat(entries.getAllValues().stream().map(AuditEntry::entityType))
                .containsExactly("STUDENT_NOTE","STUDENT_LEGAL_HOLD");
        entries.getAllValues().forEach(entry ->
                org.assertj.core.api.Assertions.assertThat(entry.newValues()).doesNotContainKey("body"));
    }
}
