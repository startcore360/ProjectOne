package com.edu360.api.payroll;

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
    @DisplayName("Bank CSV contains quoted staff and bank columns with whole-rupee INR formatting")
    void bankCsvUsesWholeRupeesAndAuditsEachStaffRow() throws Exception {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),user=UUID.randomUUID();
        UUID staff=UUID.randomUUID(),run=UUID.randomUUID();
        TenantPrincipal principal=new TenantPrincipal(tenant,user,null,null,false);
        service.setBankDetailsReadPort(bankDetails);
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),eq(tenant),eq(institution),eq(run)))
                .thenReturn("LOCKED");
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
        when(bankDetails.findForStaff(tenant,institution,staff)).thenReturn(Optional.of(
                new PayrollBankDetailsReadPort.BankDetails("Taylor Reed","Example Bank","00012345","IFSC0001")));

        var export=service.bankCsv(tenant,principal,institution,run);

        assertTrue(export.csv().contains("Staff code,Staff name,Account holder,Bank name"));
        assertTrue(export.csv().contains("\"ST-1\",\"Taylor Reed\",\"Taylor Reed\",\"Example Bank\""));
        assertTrue(export.csv().contains("\"INR 1,23,457\""));
        verify(audit).record(tenant,institution,staff,user,"BANK_EXPORT");
    }
}
