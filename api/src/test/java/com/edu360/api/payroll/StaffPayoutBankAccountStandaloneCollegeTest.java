package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import com.edu360.api.approval.StandaloneCollegeApprovals;
import com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;

/**
 * TPA-16: the shared "school ladder, else college ladder, else legacy" helper, shown on the bank change. With only
 * the college facade wired, a standalone college writes the college MONEY ladder steps.
 */
class StaffPayoutBankAccountStandaloneCollegeTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final StandaloneCollegeApprovals college = mock(StandaloneCollegeApprovals.class);
    private final BankAccountFieldEncryption encryption = new BankAccountFieldEncryption("test",
            "test:" + Base64.getEncoder().encodeToString(new byte[32]));
    private final StaffPayoutBankAccountService service = new StaffPayoutBankAccountService(jdbc,
            mock(PayrollOwnerAccessGuard.class), mock(PermissionEvaluatorService.class),
            mock(StaffPayoutBankAccessAudit.class), encryption);

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    @SuppressWarnings("unchecked")
    void standaloneCollegeBankChangeUsesTheCollegeMoneyLadder() throws Exception {
        UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), institution = UUID.randomUUID(), staff = UUID.randomUUID();
        TenantContext.set(tenant, IsolationMode.SHARED, null, "LIST", Set.of(institution), "FACULTY", ScopeType.INSTITUTION);
        service.setStandaloneCollegeApprovals(college);
        when(college.stepRoles(tenant, institution, Kind.MONEY, "FACULTY"))
                .thenReturn(List.of("PRINCIPAL_COLLEGE", "MANAGEMENT"));
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq(tenant), eq(user), eq(institution)))
                .thenAnswer(invocation -> {
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.next()).thenReturn(true);
                    when(rs.getObject(1, UUID.class)).thenReturn(staff);
                    return ((ResultSetExtractor<Object>) invocation.getArgument(1)).extractData(rs);
                });
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(tenant), eq(institution), eq(staff)))
                .thenReturn(0, 1);
        when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq(tenant), eq(institution)))
                .thenAnswer(invocation -> {
                    ResultSet rs = mock(ResultSet.class);
                    when(rs.next()).thenReturn(true);
                    when(rs.getString(1)).thenReturn("COLLEGE");
                    return ((ResultSetExtractor<Object>) invocation.getArgument(1)).extractData(rs);
                });

        var result = service.requestChange(tenant, new TenantPrincipal(tenant, user, null, null, false), institution,
                new StaffPayoutBankAccountService.BankChangeCommand("Staff member", "Example Bank",
                        "123456789012", "ABCD0123456", LocalDate.of(2026, 12, 1)));

        assertEquals("PENDING", result.approvalStatus());
        verify(college).insertSteps(eq(tenant), any(UUID.class), eq(List.of("PRINCIPAL_COLLEGE", "MANAGEMENT")),
                eq(user), any());
        verify(jdbc, never()).update(contains("INSERT INTO app.approval_step"), any(Object[].class));
    }
}
