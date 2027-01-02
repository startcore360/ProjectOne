package com.edu360.api.risk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.platformops.TenantSystemActorProvisioner;
import com.edu360.api.platformops.entitlement.ModuleEntitlementService;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.TenantState;

/** One broken school never stops the others, and a tenant without the risk module is left alone. */
class RiskJobTest {
    private final TenantRepository tenants = mock(TenantRepository.class);
    private final TenantSystemActorProvisioner actors = mock(TenantSystemActorProvisioner.class);
    private final ModuleEntitlementService modules = mock(ModuleEntitlementService.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final RiskCalculator calculator = mock(RiskCalculator.class);
    private final RiskAlerts alerts = mock(RiskAlerts.class);
    private final RiskJob job = new RiskJob(tenants, actors, modules, jdbc, calculator, alerts);
    private final UUID one = UUID.randomUUID(), two = UUID.randomUUID(), first = UUID.randomUUID(), second = UUID.randomUUID(), actor = UUID.randomUUID();

    @BeforeEach
    void twoTenants() {
        List<Tenant> all = List.of(tenant(one, TenantState.ACTIVE), tenant(two, TenantState.ACTIVE));
        when(tenants.findAllByOrderByTenantNameAsc()).thenReturn(all);
        when(modules.disabledModules(any())).thenReturn(Set.of());
        when(actors.ensureActive(any())).thenReturn(actor);
        when(jdbc.query(contains("FROM app.institution"), any(RowMapper.class), any(UUID.class))).thenReturn(List.of(first, second));
    }

    @Test
    void aFailureInOneInstitutionLeavesTheOthersRunning() {
        when(calculator.recalculate(any(), eq(first), isNull(), any())).thenThrow(new DataAccessResourceFailureException("down"));
        assertThatCode(job::nightly).doesNotThrowAnyException();
        verify(calculator).recalculate(one, second, null, actor);
        verify(calculator).recalculate(two, second, null, actor);
        verify(alerts).send(one, actor);
        verify(alerts).send(two, actor);
        assertThat(TenantContext.currentTenantId()).as("context is always cleared").isNull();
    }

    @Test
    void aFailureInOneTenantLeavesTheOthersRunning() {
        when(actors.ensureActive(one)).thenThrow(new IllegalStateException("no system user"));
        assertThatCode(job::nightly).doesNotThrowAnyException();
        verify(calculator, never()).recalculate(eq(one), any(), any(), any());
        verify(calculator, times(2)).recalculate(eq(two), any(), any(), any());
    }

    @Test
    void tenantsWithoutTheModuleAreSkipped() {
        when(modules.disabledModules(one)).thenReturn(Set.of("RISK"));
        job.nightly();
        verify(calculator, never()).recalculate(eq(one), any(), any(), any());
        verify(alerts, never()).send(eq(one), any());
    }

    @Test
    void limitsAreCheckedFieldByField() {
        assertThatCode(() -> RiskThresholds.check(new RiskThresholds.Limits(75, 65, 3, 2))).doesNotThrowAnyException();
        assertField(new RiskThresholds.Limits(65, 65, 3, 2), "criticalPercent");
        assertField(new RiskThresholds.Limits(0, 0, 3, 2), "warningPercent");
        assertField(new RiskThresholds.Limits(75, 65, null, 2), "absentDays");
        assertField(new RiskThresholds.Limits(75, 65, 3, 0), "missedAssignments");
    }

    private static void assertField(RiskThresholds.Limits limits, String field) {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> RiskThresholds.check(limits))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class, ex -> assertThat(ex.getFieldName()).isEqualTo(field));
    }

    private static Tenant tenant(UUID id, TenantState state) {
        Tenant t = mock(Tenant.class);
        when(t.getTenantId()).thenReturn(id);
        when(t.getState()).thenReturn(state);
        when(t.getIsolationMode()).thenReturn(IsolationMode.SHARED);
        return t;
    }
}
