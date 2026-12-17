package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.Base64;
import java.util.Arrays;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;

class StaffPayoutBankAccountServiceTest {
    private final JdbcTemplate jdbc=mock(JdbcTemplate.class);
    private final PayrollOwnerAccessGuard access=mock(PayrollOwnerAccessGuard.class);
    private final PermissionEvaluatorService permissions=mock(PermissionEvaluatorService.class);
    private final StaffPayoutBankAccessAudit audit=mock(StaffPayoutBankAccessAudit.class);
    private final BankAccountFieldEncryption encryption = new BankAccountFieldEncryption("test",
            "test:" + Base64.getEncoder().encodeToString(new byte[32]));
    private final StaffPayoutBankAccountService service=
            new StaffPayoutBankAccountService(jdbc,access,permissions,audit,encryption);

    @AfterEach void clearTenantContext(){TenantContext.clear();}

    @Test
    void staffFullNumberViewIsAccountScopedAndAudited() throws Exception {
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),staff=UUID.randomUUID();
        TenantPrincipal principal=new TenantPrincipal(tenant,user,null,null,false);
        when(jdbc.query(anyString(),any(RowMapper.class),eq(tenant),eq(user))).thenAnswer(invocation->{
            @SuppressWarnings("unchecked") RowMapper<Object> mapper=invocation.getArgument(1);
            ResultSet rs=mock(ResultSet.class);
            when(rs.getObject("staff_profile_id",UUID.class)).thenReturn(staff);
            when(rs.getObject("institution_id",UUID.class)).thenReturn(institution);
            when(rs.getString("institution_name")).thenReturn("Example School");
            return List.of(mapper.mapRow(rs,0));
        });
        var encryptedAccount = encryption.encrypt("123456789012");
        when(jdbc.query(org.mockito.ArgumentMatchers.argThat(sql->sql!=null && sql.contains("SELECT b.account_holder_name")),
                any(ResultSetExtractor.class),eq(tenant),eq(institution),eq(staff))).thenAnswer(invocation->{
            @SuppressWarnings("unchecked") ResultSetExtractor<Object> extractor=invocation.getArgument(1);
            ResultSet rs=mock(ResultSet.class);
            when(rs.next()).thenReturn(true);
            when(rs.getString("account_holder_name")).thenReturn("Staff member");
            when(rs.getString("bank_name")).thenReturn("Example Bank");
            when(rs.getString("account_number")).thenReturn(null);
            when(rs.getBytes("account_number_ciphertext")).thenReturn(encryptedAccount.ciphertext());
            when(rs.getString("account_number_key_id")).thenReturn("test");
            when(rs.getString("account_number_last4")).thenReturn("9012");
            when(rs.getString("ifsc_code")).thenReturn("ABCD0123456");
            when(rs.getDate("effective_from")).thenReturn(java.sql.Date.valueOf("2026-01-01"));
            return extractor.extractData(rs);
        });
        when(jdbc.query(org.mockito.ArgumentMatchers.argThat(sql->sql!=null && sql.contains("CASE WHEN ar.status")),
                any(ResultSetExtractor.class),eq(tenant),eq(institution),eq(staff))).thenReturn("NONE");

        var rows=service.ownAccounts(tenant,principal);

        assertEquals(1,rows.size());
        assertEquals("123456789012",rows.get(0).accountNumber());
        verify(permissions).authorize(any(),eq("SELF_SERVICE_VIEW"),any(),any());
        verify(audit).record(tenant,institution,staff,user,"STAFF_SELF_VIEW");
    }

    @Test
    void adminAccountReadModelMasksFullNumberAndMissingAccountHasNoNumber() throws Exception {
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),staff=UUID.randomUUID();
        when(jdbc.query(anyString(),any(RowMapper.class),eq(tenant),eq(institution))).thenAnswer(invocation->{
            @SuppressWarnings("unchecked") RowMapper<Object> mapper=invocation.getArgument(1);
            ResultSet rs=mock(ResultSet.class);
            when(rs.getObject("staff_profile_id",UUID.class)).thenReturn(staff);
            when(rs.getString("staff_code")).thenReturn("ST-1");
            when(rs.getString("full_name")).thenReturn("Staff member");
            when(rs.getString("account_holder_name")).thenReturn("Staff member");
            when(rs.getString("bank_name")).thenReturn("Example Bank");
            when(rs.getString("account_last4")).thenReturn("9012");
            when(rs.getString("ifsc_code")).thenReturn("ABCD0123456");
            when(rs.getDate("effective_from")).thenReturn(java.sql.Date.valueOf("2026-01-01"));
            return List.of(mapper.mapRow(rs,0));
        });

        var rows=service.adminAccounts(tenant,new TenantPrincipal(tenant,user,null,null,false),institution);

        assertEquals("•••• 9012",rows.get(0).maskedAccountNumber());
        assertEquals("AVAILABLE",rows.get(0).status());
        assertFalse(rows.get(0).toString().contains("123456789012"));
        verify(access).authorizeSalaryView(any(),eq(institution),eq(staff));
    }

    @Test
    void runChecklistIncludesFormerPayrollLineStaffWithMissingApprovedBankDetails() throws Exception {
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),staff=UUID.randomUUID(),run=UUID.randomUUID();
        when(jdbc.query(anyString(),any(RowMapper.class),eq(tenant),eq(institution),eq(run))).thenAnswer(invocation->{
            @SuppressWarnings("unchecked") RowMapper<Object> mapper=invocation.getArgument(1);
            ResultSet rs=mock(ResultSet.class);
            when(rs.getObject("staff_profile_id",UUID.class)).thenReturn(staff);
            when(rs.getString("staff_code")).thenReturn("FORMER-1");
            when(rs.getString("full_name")).thenReturn("Former staff member");
            when(rs.getString("account_last4")).thenReturn(null);
            return List.of(mapper.mapRow(rs,0));
        });

        var rows=service.adminAccountsForRun(tenant,new TenantPrincipal(tenant,user,null,null,false),institution,run);

        assertEquals(1,rows.size());
        assertEquals("MISSING",rows.get(0).status());
        assertNull(rows.get(0).maskedAccountNumber());
        verify(access).authorizeSalaryView(any(),eq(institution),eq(staff));
    }

    @Test
    void payrollRunChecklistMasksEncryptedAccountUsingStoredLastFour() throws Exception {
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),staff=UUID.randomUUID(),run=UUID.randomUUID();
        when(jdbc.query(org.mockito.ArgumentMatchers.argThat(sql -> sql!=null && sql.contains("COALESCE(b.account_number_last4,right(b.account_number,4))")),
                any(RowMapper.class),eq(tenant),eq(institution),eq(run))).thenAnswer(invocation->{
            @SuppressWarnings("unchecked") RowMapper<Object> mapper=invocation.getArgument(1);
            ResultSet rs=mock(ResultSet.class);
            when(rs.getObject("staff_profile_id",UUID.class)).thenReturn(staff);
            when(rs.getString("staff_code")).thenReturn("ST-ENCRYPTED");
            when(rs.getString("full_name")).thenReturn("Staff member");
            when(rs.getString("account_holder_name")).thenReturn("Staff member");
            when(rs.getString("bank_name")).thenReturn("Example Bank");
            when(rs.getString("account_last4")).thenReturn("9012");
            when(rs.getString("ifsc_code")).thenReturn("ABCD0123456");
            when(rs.getDate("effective_from")).thenReturn(java.sql.Date.valueOf("2026-01-01"));
            return List.of(mapper.mapRow(rs,0));
        });

        var rows=service.adminAccountsForRun(tenant,new TenantPrincipal(tenant,user,null,null,false),institution,run);

        assertEquals("•••• 9012",rows.get(0).maskedAccountNumber());
        assertEquals("AVAILABLE",rows.get(0).status());
        verify(access).authorizeSalaryView(any(),eq(institution),eq(staff));
    }

    @Test
    void bankChangeRequestCreatesPendingSharedInboxApproval() throws Exception {
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),staff=UUID.randomUUID();
        TenantContext.set(tenant,IsolationMode.SHARED,null,"LIST",Set.of(institution),"TEACHER",ScopeType.INSTITUTION);
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),eq(tenant),eq(user),eq(institution)))
                .thenAnswer(invocation->{
                    @SuppressWarnings("unchecked") ResultSetExtractor<Object> extractor=invocation.getArgument(1);
                    ResultSet rs=mock(ResultSet.class);
                    when(rs.next()).thenReturn(true);
                    when(rs.getObject(1,UUID.class)).thenReturn(staff);
                    return extractor.extractData(rs);
                });
        when(jdbc.queryForObject(anyString(),eq(Integer.class),eq(tenant),eq(institution),eq(staff)))
                .thenReturn(0,1);
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),eq(tenant),eq(institution)))
                .thenAnswer(invocation->{
                    @SuppressWarnings("unchecked") ResultSetExtractor<Object> extractor=invocation.getArgument(1);
                    ResultSet rs=mock(ResultSet.class);
                    when(rs.next()).thenReturn(true);
                    when(rs.getString(1)).thenReturn("SCHOOL");
                    return extractor.extractData(rs);
                });

        var result=service.requestChange(tenant,new TenantPrincipal(tenant,user,null,null,false),institution,
                new StaffPayoutBankAccountService.BankChangeCommand("Staff member","Example Bank",
                        "123456789012","ABCD0123456",LocalDate.of(2026,12,1)));

        assertEquals("PENDING",result.approvalStatus());
        verify(permissions).authorize(any(),eq("SELF_SERVICE_VIEW"),any(),any());
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("INSERT INTO app.approval_request"),any(Object[].class));
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("INSERT INTO app.approval_step"),any(Object[].class));
        org.mockito.ArgumentCaptor<Object[]> bankValues = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("INSERT INTO app.staff_payout_bank_revision"),bankValues.capture());
        assertNull(bankValues.getValue()[7]);
        assertEquals("123456789012", encryption.decrypt((byte[]) bankValues.getValue()[8], (String) bankValues.getValue()[9]));
        assertFalse(Arrays.toString(bankValues.getValue()).contains("123456789012"));
    }
}
