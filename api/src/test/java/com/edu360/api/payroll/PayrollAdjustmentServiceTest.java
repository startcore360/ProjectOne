package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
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
class PayrollAdjustmentServiceTest {
    private static final UUID TENANT=UUID.randomUUID(),INSTITUTION=UUID.randomUUID();
    private static final UUID RUN=UUID.randomUUID(),LINE=UUID.randomUUID(),USER=UUID.randomUUID();
    @Mock JdbcTemplate jdbc;
    @Mock PayrollOwnerAccessGuard access;
    @InjectMocks PayrollAdjustmentService service;

    @Test
    @DisplayName("Bonus and arrears increase gross and net and retain their reason as separate payslip lines")
    void bonusIsASeparateEarningAdjustment() throws Exception {
        stubLine("DRAFT",new BigDecimal("1000"),new BigDecimal("1000"));
        var result=service.add(TENANT,principal(),INSTITUTION,RUN,LINE,
                new PayrollAdjustmentService.AdjustmentCommand("BONUS",new BigDecimal("250"),"Approved bonus"));
        assertEquals("BONUS",result.kind());
        verify(jdbc).update(anyString(),eq(TENANT),any(UUID.class),eq(LINE),eq(INSTITUTION),
                eq("BONUS"),eq(new BigDecimal("250")),eq("Approved bonus"),eq(USER));
        verify(jdbc).update(anyString(),eq(new BigDecimal("1250")),eq(new BigDecimal("1250")),eq(TENANT),eq(LINE));
    }

    @Test
    @DisplayName("Advance recovery reduces take-home pay without hiding the adjustment in component deductions")
    void advanceRecoveryIsShownSeparately() throws Exception {
        stubLine("DRAFT",new BigDecimal("1000"),new BigDecimal("1000"));
        service.add(TENANT,principal(),INSTITUTION,RUN,LINE,
                new PayrollAdjustmentService.AdjustmentCommand("ADVANCE_RECOVERY",new BigDecimal("300"),"Monthly advance recovery"));
        verify(jdbc).update(anyString(),eq(new BigDecimal("1000")),eq(new BigDecimal("700")),eq(TENANT),eq(LINE));
    }

    @Test
    @DisplayName("A locked payroll refuses new adjustments")
    void lockedPayrollRefusesAdjustment() throws Exception {
        stubLine("LOCKED",new BigDecimal("1000"),new BigDecimal("1000"));
        assertThrows(RuntimeException.class,()->service.add(TENANT,principal(),INSTITUTION,RUN,LINE,
                new PayrollAdjustmentService.AdjustmentCommand("ARREARS",new BigDecimal("100"),"Approved arrears")));
    }

    private void stubLine(String status,BigDecimal gross,BigDecimal net) throws Exception {
        when(jdbc.query(anyString(),any(ResultSetExtractor.class),eq(TENANT),eq(INSTITUTION),eq(RUN),eq(LINE)))
                .thenAnswer(invocation->{
                    @SuppressWarnings("unchecked") ResultSetExtractor<Object> extractor=invocation.getArgument(1);
                    ResultSet rs=mock(ResultSet.class);
                    when(rs.next()).thenReturn(true);
                    when(rs.getObject("payroll_line_id",UUID.class)).thenReturn(LINE);
                    when(rs.getObject("payroll_run_id",UUID.class)).thenReturn(RUN);
                    when(rs.getBigDecimal("gross_amount")).thenReturn(gross);
                    when(rs.getBigDecimal("earnings")).thenReturn(BigDecimal.ZERO);
                    when(rs.getBigDecimal("deductions")).thenReturn(BigDecimal.ZERO);
                    when(rs.getBigDecimal("net_amount")).thenReturn(net);
                    when(rs.getString("status")).thenReturn(status);
                    return extractor.extractData(rs);
                });
    }
    private TenantPrincipal principal(){return new TenantPrincipal(TENANT,USER,null,null,false);}
}
