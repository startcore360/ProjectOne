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

/** QA TC-23 (22 Dec 2026): a waiting notice can be rejected (final, with a reason) or withdrawn by its author. */
class NoticeRejectWithdrawTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final CampusOperationsService service = new CampusOperationsService(jdbc, permissions, mock(AuditLogService.class));
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), notice = UUID.randomUUID();
    private final UUID author = UUID.randomUUID(), principalUser = UUID.randomUUID();
    private final TenantPrincipal authorP = new TenantPrincipal(tenant, author, UserType.STAFF, "Admin", false);
    private final TenantPrincipal principalP = new TenantPrincipal(tenant, principalUser, UserType.STAFF, "Principal", false);

    @SuppressWarnings("unchecked")
    private void row(String status) {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(), any(), any()))
                .thenReturn(Map.of("createdBy", author, "status", status, "title", "Sports day"));
    }

    @Test
    void approverRejectsWaitingNoticeWithReason() {
        row("PENDING_APPROVAL");
        Map<String, Object> result = service.rejectNotice(tenant, principalP, institution, notice, "  Wrong date  ");
        assertThat(result.get("status")).isEqualTo("REJECTED");
        verify(jdbc).update(argThat((String sql) -> sql.contains("status='REJECTED'")),
                eq(principalUser), eq("Wrong date"), eq(tenant), eq(institution), eq(notice));
    }

    @Test
    void rejectionNeedsAReason() {
        assertThatThrownBy(() -> service.rejectNotice(tenant, principalP, institution, notice, " "))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("reason");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void authorCannotRejectOwnNotice() {
        row("PENDING_APPROVAL");
        assertThatThrownBy(() -> service.rejectNotice(tenant, authorP, institution, notice, "No"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Withdraw it instead");
    }

    @Test
    void onlyAWaitingNoticeCanBeRejected() {
        row("PUBLISHED");
        assertThatThrownBy(() -> service.rejectNotice(tenant, principalP, institution, notice, "No"))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("not awaiting approval");
    }

    @Test
    void authorWithdrawsWaitingNoticeToDraft() {
        row("PENDING_APPROVAL");
        Map<String, Object> result = service.withdrawNotice(tenant, authorP, institution, notice);
        assertThat(result.get("status")).isEqualTo("DRAFT");
        verify(jdbc).update(argThat((String sql) -> sql.contains("status='DRAFT'")), eq(tenant), eq(institution), eq(notice));
    }

    @Test
    void someoneElseCannotWithdraw() {
        row("PENDING_APPROVAL");
        assertThatThrownBy(() -> service.withdrawNotice(tenant, principalP, institution, notice))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Only the person who prepared");
    }

    @Test
    void rejectedNoticeCannotBeWithdrawn() {
        row("REJECTED");
        assertThatThrownBy(() -> service.withdrawNotice(tenant, authorP, institution, notice))
                .isInstanceOf(BusinessRuleViolationException.class);
    }
}
