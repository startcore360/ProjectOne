package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;

@ExtendWith(MockitoExtension.class)
class PayrollSensitiveAccessServiceTest {
    @Mock JdbcTemplate jdbc;
    @Mock PayrollOwnerAccessGuard access;
    @Mock PayrollSensitiveAccessAudit audit;
    @Mock PermissionEvaluatorService permissions;
    @Mock PayrollBankDetailsReadPort bankDetails;
    @InjectMocks PayrollSensitiveAccessService service;

    @Test
    @DisplayName("A payslip file lookup is scoped to the signed-in staff account")
    void otherStaffPayslipCannotBeResolved() {
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),payslip=UUID.randomUUID();
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),eq(tenant),eq(payslip),eq(user))).thenReturn(null);
        assertThrows(ResourceNotFoundException.class,()->service.ownPayslipFileId(
                tenant,new TenantPrincipal(tenant,user,null,null,false),payslip));
    }

    @Test
    @DisplayName("Staff self-service list returns only the signed-in account's payslips and audits each row")
    void ownPayslipListIsAccountScopedAndAudited() throws Exception {
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();
        UUID staff=UUID.randomUUID(),payslip=UUID.randomUUID(),file=UUID.randomUUID();
        when(jdbc.query(anyString(),any(RowMapper.class),eq(tenant),eq(user)))
                .thenAnswer(invocation->{
                    @SuppressWarnings("unchecked") RowMapper<Object> mapper=invocation.getArgument(1);
                    ResultSet rs=mock(ResultSet.class);
                    when(rs.getObject("payroll_payslip_id",UUID.class)).thenReturn(payslip);
                    when(rs.getObject("file_object_id",UUID.class)).thenReturn(file);
                    when(rs.getObject("staff_profile_id",UUID.class)).thenReturn(staff);
                    when(rs.getObject("institution_id",UUID.class)).thenReturn(institution);
                    when(rs.getString("staff_code")).thenReturn("OWN-1");
                    when(rs.getString("full_name")).thenReturn("Staff member");
                    when(rs.getDate("payroll_month")).thenReturn(java.sql.Date.valueOf("2026-11-01"));
                    return List.of(mapper.mapRow(rs,0));
                });
        var rows=service.ownPayslips(tenant,new TenantPrincipal(tenant,user,null,null,false));
        assertEquals(1,rows.size());
        assertEquals(payslip,rows.get(0).payslipId());
        verify(permissions).authorize(any(),eq("SELF_SERVICE_VIEW"),any(),any());
        verify(audit).record(tenant,institution,staff,user,"PAYSLIP");
    }

    @Test
    @DisplayName("Staff file lookup is restricted to their own user account and returns the stored file identifier")
    void ownPayslipFileLookupIsAccountScoped() {
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();
        UUID payslip=UUID.randomUUID(),file=UUID.randomUUID();
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),eq(tenant),eq(payslip),eq(user)))
                .thenAnswer(invocation->{
                    @SuppressWarnings("unchecked") ResultSetExtractor<Object> extractor=invocation.getArgument(1);
                    ResultSet rs=mock(ResultSet.class);
                    when(rs.next()).thenReturn(true);
                    when(rs.getObject("file_object_id",UUID.class)).thenReturn(file);
                    when(rs.getObject("institution_id",UUID.class)).thenReturn(institution);
                    return extractor.extractData(rs);
                });
        assertEquals(file,service.ownPayslipFileId(tenant,
                new TenantPrincipal(tenant,user,null,null,false),payslip));
        verify(permissions).authorize(any(),eq("SELF_SERVICE_VIEW"),any(),any());
    }

    @Test
    @DisplayName("Staff with missing approved bank details are omitted from CSV rather than exported with blanks")
    void bankCsvOmitsMissingBankAccounts() throws Exception {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),user=UUID.randomUUID();
        UUID staff=UUID.randomUUID(),run=UUID.randomUUID();
        TenantPrincipal principal=new TenantPrincipal(tenant,user,null,null,false);
        service.setBankDetailsReadPort(bankDetails);
        when(jdbc.query(org.mockito.ArgumentMatchers.argThat(sql->sql!=null && sql.contains("SELECT status")),
                any(org.springframework.jdbc.core.ResultSetExtractor.class),eq(tenant),eq(institution),eq(run)))
                .thenReturn("LOCKED");
        when(jdbc.query(org.mockito.ArgumentMatchers.argThat(sql->sql!=null && sql.contains("SELECT payroll_month")),
                any(org.springframework.jdbc.core.ResultSetExtractor.class),eq(tenant),eq(institution),eq(run)))
                .thenReturn(java.time.LocalDate.of(2026,11,1));
        when(jdbc.query(anyString(),any(RowMapper.class),eq(tenant),eq(institution),eq(run)))
                .thenAnswer(invocation->{
                    @SuppressWarnings("unchecked") RowMapper<Object> mapper=invocation.getArgument(1);
                    ResultSet rs=mock(ResultSet.class);
                    when(rs.getObject("staff_profile_id",UUID.class)).thenReturn(staff);
                    when(rs.getString("staff_code")).thenReturn("ST-MISSING");
                    when(rs.getString("full_name")).thenReturn("Staff member");
                    when(rs.getBigDecimal("net_amount")).thenReturn(new BigDecimal("5000"));
                    return List.of(mapper.mapRow(rs,0));
                });
        when(bankDetails.findForStaff(tenant,institution,staff,java.time.LocalDate.of(2026,11,30))).thenReturn(Optional.empty());

        var export=service.bankCsv(tenant,principal,institution,run);

        assertTrue(export.csv().startsWith("Staff code,Staff name,Account holder"));
        org.junit.jupiter.api.Assertions.assertFalse(export.csv().contains("ST-MISSING"));
        org.mockito.Mockito.verify(audit,org.mockito.Mockito.never()).record(
                tenant,institution,staff,user,"BANK_EXPORT");
    }

    @Test
    @DisplayName("Bank CSV contains quoted staff and bank columns with whole-rupee INR formatting")
    void bankCsvUsesWholeRupeesAndAuditsEachStaffRow() throws Exception {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),user=UUID.randomUUID();
        UUID staff=UUID.randomUUID(),run=UUID.randomUUID();
        TenantPrincipal principal=new TenantPrincipal(tenant,user,null,null,false);
        service.setBankDetailsReadPort(bankDetails);
        when(jdbc.query(org.mockito.ArgumentMatchers.argThat(sql->sql!=null && sql.contains("SELECT status")),
                any(ResultSetExtractor.class),eq(tenant),eq(institution),eq(run)))
                .thenReturn("LOCKED");
        when(jdbc.query(org.mockito.ArgumentMatchers.argThat(sql->sql!=null && sql.contains("SELECT payroll_month")),
                any(ResultSetExtractor.class),eq(tenant),eq(institution),eq(run)))
                .thenReturn(java.time.LocalDate.of(2026,11,1));
        when(jdbc.query(anyString(),any(RowMapper.class),eq(tenant),eq(institution),eq(run)))
                .thenAnswer(invocation->{
                    @SuppressWarnings("unchecked") RowMapper<Object> mapper=invocation.getArgument(1);
                    ResultSet rs=mock(ResultSet.class);
                    when(rs.getObject("staff_profile_id",UUID.class)).thenReturn(staff);
                    when(rs.getString("staff_code")).thenReturn("ST-1");
                    when(rs.getString("full_name")).thenReturn("Taylor Reed");
                    when(rs.getBigDecimal("net_amount")).thenReturn(new BigDecimal("123456.50"));
                    return List.of(mapper.mapRow(rs,0));
                });
        when(bankDetails.findForStaff(tenant,institution,staff,java.time.LocalDate.of(2026,11,30))).thenReturn(Optional.of(
                new PayrollBankDetailsReadPort.BankDetails("Taylor Reed","Example Bank","00012345","IFSC0001")));

        var export=service.bankCsv(tenant,principal,institution,run);

        assertTrue(export.csv().contains("Staff code,Staff name,Account holder,Bank name"));
        assertTrue(export.csv().contains("\"ST-1\",\"Taylor Reed\",\"Taylor Reed\",\"Example Bank\""));
        assertTrue(export.csv().contains("\"INR 1,23,457\""));
        verify(audit).record(tenant,institution,staff,user,"BANK_EXPORT");
    }

    @Test
    @DisplayName("Own salary is limited to the signed-in account and approved changes, and each view is recorded")
    void ownSalaryIsAccountScopedApprovedOnlyAndAudited() throws Exception {
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID(),staff=UUID.randomUUID();
        when(jdbc.query(org.mockito.ArgumentMatchers.argThat((String sql)->sql!=null && sql.contains("d.decision='APPROVED'")
                && sql.contains("sp.user_account_id=?")),any(RowMapper.class),eq(tenant),eq(user))).thenAnswer(invocation->{
                    @SuppressWarnings("unchecked") RowMapper<Object> mapper=invocation.getArgument(1);
                    ResultSet rs=mock(ResultSet.class);
                    when(rs.getObject("institution_id",UUID.class)).thenReturn(institution);
                    when(rs.getObject("staff_profile_id",UUID.class)).thenReturn(staff);
                    when(rs.getString("institution_name")).thenReturn("Demo School");
                    when(rs.getDate("effective_from")).thenReturn(java.sql.Date.valueOf("2026-12-26"));
                    when(rs.getBigDecimal("basic_amount")).thenReturn(new java.math.BigDecimal("80000.00"));
                    when(rs.getBigDecimal("monthly_earnings")).thenReturn(new java.math.BigDecimal("90000.00"));
                    return List.of(mapper.mapRow(rs,0));
                });
        var rows=service.ownSalary(tenant,new TenantPrincipal(tenant,user,null,null,false));
        assertEquals(new java.math.BigDecimal("90000.00"),rows.get(0).monthlyEarnings());
        verify(permissions).authorize(any(),eq("SELF_SERVICE_VIEW"),any(),any());
        verify(audit).record(tenant,institution,staff,user,"SALARY_ASSIGNMENT");
    }
}
