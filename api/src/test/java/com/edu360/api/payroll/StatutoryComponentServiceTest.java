package com.edu360.api.payroll;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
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
class StatutoryComponentServiceTest {
    @Mock JdbcTemplate jdbc;
    @Mock PayrollOwnerAccessGuard access;
    @Mock PayrollSensitiveAccessAudit audit;
    @InjectMocks StatutoryComponentService service;

    @Test
    @DisplayName("Statutory percentage is the exact Admin-configured value and is accompanied by accountant guidance")
    void storesAdminConfiguredStatutoryPercentage() {
        UUID tenant=UUID.randomUUID(),institution=UUID.randomUUID(),user=UUID.randomUUID();
        when(jdbc.query(anyString(),org.mockito.ArgumentMatchers.<ResultSetExtractor<UUID>>any(),
                eq(tenant),eq(institution),eq("PROVIDENT_FUND"))).thenReturn(null);
        var result=service.save(tenant,new TenantPrincipal(tenant,user,null,null,false),institution,
                new StatutoryComponentService.ComponentCommand("PROVIDENT_FUND",null,"DEDUCTION",
                        "PERCENTAGE_OF_BASIC",null,new BigDecimal("12.5"),true));
        assertEquals(new BigDecimal("12.5"),result.percentage());
        assertEquals(StatutoryComponentService.ACCOUNTANT_NOTICE,result.accountantNotice());
    }
}
