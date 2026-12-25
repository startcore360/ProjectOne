package com.edu360.api.payroll;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

/** FN-49 (decision 23 Dec 2026): a fixed earning called "basic" pays basic twice, whatever its amount. */
class SalaryTemplateBasicLineTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final SalaryTemplateService service = new SalaryTemplateService(jdbc, mock(PayrollOwnerAccessGuard.class),
            mock(PayrollSensitiveAccessAudit.class));
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID();

    @Test
    void basicLinesAreRecognisedByCodeOrName() {
        assertThat(SalaryTemplateService.isBasicLine("BP", "Basic Pay")).isTrue();
        assertThat(SalaryTemplateService.isBasicLine("BASIC", "Pay")).isTrue();
        assertThat(SalaryTemplateService.isBasicLine("HRA", "House Rent Allowance")).isFalse();
        assertThat(SalaryTemplateService.isBasicLine(null, null)).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void templateWithBasicPayOfADifferentAmountIsRefused() {
        when(jdbc.query(contains("FROM app.salary_component"), any(ResultSetExtractor.class), any(), any(), any()))
                .thenReturn(Map.of("kind", "EARNING", "basis", "FIXED", "code", "BP", "name", "Basic Pay"));
        var command = new SalaryTemplateService.TemplateCommand("TEACHING", "QA teaching", new BigDecimal("26000"),
                List.of(new SalaryTemplateService.TemplateComponent(UUID.randomUUID(), new BigDecimal("25000"), null)));
        assertThatThrownBy(() -> service.create(tenant, new TenantPrincipal(tenant, UUID.randomUUID(), UserType.STAFF, "Admin", false),
                institution, command)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Basic Pay");
        verify(jdbc, never()).update(contains("INSERT INTO app.salary_template"), any(Object[].class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void otherFixedEarningsAreAllowed() {
        when(jdbc.query(contains("FROM app.salary_component"), any(ResultSetExtractor.class), any(), any(), any()))
                .thenReturn(Map.of("kind", "EARNING", "basis", "FIXED", "code", "TA", "name", "Travel allowance"));
        var command = new SalaryTemplateService.TemplateCommand("TEACHING", "QA teaching", new BigDecimal("26000"),
                List.of(new SalaryTemplateService.TemplateComponent(UUID.randomUUID(), new BigDecimal("2000"), null)));
        service.create(tenant, new TenantPrincipal(tenant, UUID.randomUUID(), UserType.STAFF, "Admin", false), institution, command);
        verify(jdbc).update(contains("(tenant_id,salary_template_id,institution_id,staff_category"), any(Object[].class));
    }
}
