package com.edu360.api.payroll;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import com.edu360.api.config.TenantPrincipal;

@ExtendWith(MockitoExtension.class)
class PayrollSensitiveAccessAuditTest {
    @Mock JdbcTemplate jdbc;
    @InjectMocks PayrollSensitiveAccessAudit audit;

    @Test
    @DisplayName("Salary component and template views are audited without attaching an individual staff profile")
    void salaryStructureViewIsAuditedWithoutStaffSubject() {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),viewer=UUID.randomUUID();
        audit.recordStructureView(tenant,institution,viewer,"SALARY_COMPONENTS");
        verify(jdbc).update(anyString(),eq(tenant),any(UUID.class),eq(institution),org.mockito.ArgumentMatchers.isNull(),eq(viewer),eq("SALARY_COMPONENTS"));
    }

    @Test
    @DisplayName("Every payslip file read appends a salary-view audit row without copying salary data")
    void payslipDownloadIsAudited() throws Exception {
        UUID tenant=UUID.randomUUID(), institution=UUID.randomUUID(), staff=UUID.randomUUID();
        UUID viewer=UUID.randomUUID(), file=UUID.randomUUID();
        TenantPrincipal principal=new TenantPrincipal(tenant,viewer,null,null,false);
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),eq(tenant),eq(file)))
                .thenAnswer(invocation->{
                    @SuppressWarnings("unchecked") ResultSetExtractor<Object> extractor=invocation.getArgument(1);
                    ResultSet rs=org.mockito.Mockito.mock(ResultSet.class);
                    when(rs.next()).thenReturn(true);
                    when(rs.getObject("institution_id",UUID.class)).thenReturn(institution);
                    when(rs.getObject("staff_profile_id",UUID.class)).thenReturn(staff);
                    return extractor.extractData(rs);
                });

        audit.recordPayslipView(principal,file);

        verify(jdbc).update(anyString(),eq(tenant),any(UUID.class),eq(institution),eq(staff),eq(viewer),eq("PAYSLIP"));
    }

    @Test
    @DisplayName("Salary-view audit records contain only tenant, institution, staff, viewer and view kind")
    void salaryViewAuditStoresIdentifiersOnly() {
        UUID tenant=UUID.randomUUID(), institution=UUID.randomUUID(), staff=UUID.randomUUID(), viewer=UUID.randomUUID();
        audit.record(tenant,institution,staff,viewer,"BANK_EXPORT");
        verify(jdbc).update(anyString(),eq(tenant),any(UUID.class),eq(institution),eq(staff),eq(viewer),eq("BANK_EXPORT"));
    }
}
