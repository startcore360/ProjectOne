package com.edu360.api.finance;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.UUID;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** FN-50: the dues list shows amounts, so it needs LEDGER_VIEW ("fee reports"), not the yes/no DUES_STATUS_VIEW. */
class FeeDuesReportPermissionTest {
    @Test
    void duesReportChecksLedgerView() {
        NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        FeeSetupService service = new FeeSetupService(jdbc, permissions, mock(AuditLogService.class),
                mock(FeeAssignmentService.class));
        UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID();
        service.dues(tenant, new TenantPrincipal(tenant, UUID.randomUUID(), UserType.STAFF, "Accountant", false), institution);
        verify(permissions).authorize(any(RbacPrincipal.class), eq("LEDGER_VIEW"), eq(RbacScope.institution(institution)), eq(RbacTarget.NONE));
        verify(permissions, never()).authorize(any(RbacPrincipal.class), eq("DUES_STATUS_VIEW"), any(RbacScope.class), any(RbacTarget.class));
    }
}
