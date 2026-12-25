package com.edu360.api.campusops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

/** TPA-16: a role with only NOTICE_SUBMIT (e.g. a standalone school's School Admin) writes notices that always wait for approval. */
class NoticeSubmitForApprovalTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final CampusOperationsService service = new CampusOperationsService(jdbc, permissions, mock(AuditLogService.class));
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), user = UUID.randomUUID();
    private final TenantPrincipal admin = new TenantPrincipal(tenant, user, UserType.STAFF, "Admin", false);

    private void grant(String... actions) {
        Set<String> granted = Set.of(actions);
        when(permissions.can(any(RbacPrincipal.class), anyString(), any(RbacScope.class), any(RbacTarget.class)))
                .thenAnswer(inv -> granted.contains(inv.<String>getArgument(1)) ? PermissionDecision.allow()
                        : PermissionDecision.deny("ACTION_NOT_GRANTED", "No."));
    }

    private NoticeBulletinController.NoticeRequest request(boolean approvalRequired) {
        return new NoticeBulletinController.NoticeRequest(institution, "Sports day", "Friday at 9.", null, null, null,
                false, false, "INSTITUTION", null, null, approvalRequired);
    }

    @SuppressWarnings("unchecked")
    private void draftRow() {
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(), any(), any()))
                .thenReturn(Map.of("createdBy", user, "approvalRequired", false, "status", "DRAFT", "urgent", false));
    }

    @Test
    void submitOnlyRoleSavesTheDraftAsNeedingApprovalEvenWhenNotAsked() {
        grant("NOTICE_SUBMIT");
        service.saveNoticeDraft(tenant, admin, request(false));
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(eq(insertSql()), args.capture());
        // approval_required is the 12th bind value of the insert
        assertThat(args.getValue()[11]).isEqualTo(true);
    }

    @Test
    void submitOnlyRoleCanNeverPublishDirectly() {
        grant("NOTICE_SUBMIT");
        draftRow();
        Map<String, Object> result = service.publishNoticeDraft(tenant, admin, institution, UUID.randomUUID());
        assertThat(result.get("status")).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void publisherStillPublishesDirectly() {
        grant("NOTICE_PUBLISH_INSTITUTION");
        draftRow();
        Map<String, Object> result = service.publishNoticeDraft(tenant, admin, institution, UUID.randomUUID());
        assertThat(result.get("status")).isEqualTo("PUBLISHED");
    }

    @Test
    void roleWithNeitherActionIsRefused() {
        grant();
        doThrow(new UnauthorizedException("No.")).when(permissions)
                .authorize(any(RbacPrincipal.class), eq("NOTICE_PUBLISH_INSTITUTION"), any(RbacScope.class), any(RbacTarget.class));
        assertThatThrownBy(() -> service.saveNoticeDraft(tenant, admin, request(true))).isInstanceOf(UnauthorizedException.class);
        verify(jdbc, never()).update(eq(insertSql()), any(Object[].class));
    }

    @Test
    void staffOnlyAudienceIsKeptWhenRolesAreTheTarget() {
        // FN-48: the page always sends targetKind ROLE; the chosen audience must not become INSTITUTION.
        grant("NOTICE_PUBLISH_INSTITUTION");
        service.saveNoticeDraft(tenant, admin, new NoticeBulletinController.NoticeRequest(institution, "Staff meeting",
                "Friday at 4.", java.util.List.of(), "ROLE", null, false, false, "STAFF", null, null, false));
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(eq(insertSql()), args.capture());
        assertThat(args.getValue()[9]).isEqualTo("STAFF");
        assertThat(args.getValue()[10]).isNull();
    }

    private static String insertSql() {
        return """
          INSERT INTO app.notice_bulletin(id,tenant_id,institution_id,title,body,target_roles_json,is_urgent,
            requires_acknowledgment,status,created_by,audience_kind,audience_id,approval_required,expires_at)
          VALUES (?,?,?,?,?,?::jsonb,?,?,'DRAFT',?,?,?, ?,?)
          """;
    }
}
