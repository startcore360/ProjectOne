package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;

class ExaminationServiceC14Test {
    @Test
    void withheldHallTicketOverrideRequiresAnAuditReasonBeforeLookup() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        ExaminationService service=new ExaminationService(jdbc,mock(PermissionEvaluatorService.class));
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID();

        assertThatThrownBy(()->service.overrideHallTicket(tenant,
                new TenantPrincipal(tenant,user,null,"Examination officer",false),UUID.randomUUID()," "))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Enter a reason");

        verify(jdbc,never()).queryForMap(anyString(),any(Object[].class));
    }
}
