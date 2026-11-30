package com.edu360.api.t10;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

class NoticeAudienceIsolationTest {
    @Test
    void guardianNoticeQueryRequiresOwnActiveLinkAndMatchingInstitutionAndChildAcademicScope() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        T10DomainService service = new T10DomainService(jdbc,
                mock(PermissionEvaluatorService.class), mock(AuditLogService.class));
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), guardian = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        TenantPrincipal parent = new TenantPrincipal(tenant, guardian, UserType.GUARDIAN, "Parent", false);

        assertThat(service.listNotices(tenant, parent, institution)).isEmpty();

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForList(sql.capture(), args.capture());
        assertThat(sql.getValue()).contains("gl.status='ACTIVE'", "gp.user_account_id=?",
                "sp.institution_id=n.institution_id", "se.institution_id=sp.institution_id",
                "sec.class_id=n.audience_id", "sec.section_id=n.audience_id",
                "sem.semester_id=n.audience_id", "pr.program_id=n.audience_id");
        assertThat(args.getValue()).contains(tenant, institution, guardian);
    }
}
