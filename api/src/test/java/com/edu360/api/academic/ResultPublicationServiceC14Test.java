package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionEvaluatorService;

class ResultPublicationServiceC14Test {
    private ResultPublicationService service(JdbcTemplate jdbc) {
        return new ResultPublicationService(jdbc,mock(PermissionEvaluatorService.class),
                mock(ApprovalRequestRepository.class),mock(ApprovalStepRepository.class));
    }

    @Test
    void withdrawalRequiresReasonBeforeReadingPublication() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID();

        assertThatThrownBy(()->service(jdbc).withdraw(tenant,
                new TenantPrincipal(tenant,user,null,"Principal",false),UUID.randomUUID()," "))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Enter a reason");

        verify(jdbc,never()).queryForMap(anyString(),any(Object[].class));
    }

    @Test
    void republicationRequiresThePreviousPublicationToBeWithdrawn() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        UUID tenant=UUID.randomUUID(),user=UUID.randomUUID(),institution=UUID.randomUUID();
        when(jdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of(
                "result_publication_id",UUID.randomUUID(),"institution_id",institution,
                "exam_id",UUID.randomUUID(),"status","PUBLISHED"));

        assertThatThrownBy(()->service(jdbc).republish(tenant,
                new TenantPrincipal(tenant,user,null,"Principal",false),UUID.randomUUID()))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Withdraw the published result");

        verify(jdbc).queryForMap(anyString(),any(Object[].class));
    }
}
