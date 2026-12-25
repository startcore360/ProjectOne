package com.edu360.api.campusops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

/** FN-45 (QA RT-21, 23 Dec 2026): the author edits or discards a DRAFT notice; nobody else can, and nothing else changes. */
class NoticeDraftEditDiscardTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final CampusOperationsService service = new CampusOperationsService(jdbc, mock(PermissionEvaluatorService.class), mock(AuditLogService.class));
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), notice = UUID.randomUUID();
    private final UUID author = UUID.randomUUID();
    private final TenantPrincipal authorP = new TenantPrincipal(tenant, author, UserType.STAFF, "Admin", false);
    private final TenantPrincipal otherP = new TenantPrincipal(tenant, UUID.randomUUID(), UserType.STAFF, "Other", false);

    @SuppressWarnings("unchecked")
    private void row(String status) {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(), any(), any()))
                .thenReturn(Map.of("createdBy", author, "status", status));
    }

    private NoticeBulletinController.NoticeDraftUpdate edit(String title) {
        return new NoticeBulletinController.NoticeDraftUpdate(institution, title, "School is closed on Friday.", true);
    }

    @Test
    void authorEditsOwnDraft() {
        row("DRAFT");
        Map<String, Object> result = service.updateNoticeDraft(tenant, authorP, notice, edit("  Holiday  "));
        assertThat(result.get("status")).isEqualTo("DRAFT");
        verify(jdbc).update(argThat((String sql) -> sql.contains("SET title=?,body=?,requires_acknowledgment=?") && sql.contains("status='DRAFT'")),
                eq("Holiday"), eq("School is closed on Friday."), eq(true), eq(tenant), eq(institution), eq(notice));
    }

    @Test
    void someoneElseCannotEditTheDraft() {
        row("DRAFT");
        assertThatThrownBy(() -> service.updateNoticeDraft(tenant, otherP, notice, edit("Holiday")))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Only the person who prepared");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void aWaitingOrPublishedNoticeCannotBeEditedOrDiscarded() {
        row("PENDING_APPROVAL");
        assertThatThrownBy(() -> service.updateNoticeDraft(tenant, authorP, notice, edit("Holiday")))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Only a draft");
        row("PUBLISHED");
        assertThatThrownBy(() -> service.discardNoticeDraft(tenant, authorP, institution, notice))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Only a draft");
    }

    @Test
    void editNeedsATitleAndAMessage() {
        assertThatThrownBy(() -> service.updateNoticeDraft(tenant, authorP, notice, edit(" ")))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("title");
    }

    @Test
    void discardArchivesTheDraftInsteadOfDeletingIt() {
        row("DRAFT");
        Map<String, Object> result = service.discardNoticeDraft(tenant, authorP, institution, notice);
        assertThat(result.get("status")).isEqualTo("ARCHIVED");
        verify(jdbc).update(argThat((String sql) -> sql.contains("status='ARCHIVED'") && !sql.contains("DELETE")),
                eq(tenant), eq(institution), eq(notice));
    }
}
