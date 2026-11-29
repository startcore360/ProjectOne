package com.edu360.api.selfservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;

class OwnerSummaryServiceTest {
    private final UUID tenantId = UUID.randomUUID();
    private final TenantPrincipal caller = new TenantPrincipal(tenantId, UUID.randomUUID(), UserType.STAFF, "Owner", false);
    private NamedParameterJdbcTemplate jdbc;
    private PermissionEvaluatorService permissions;
    private OwnerSummaryService service;

    @BeforeEach
    void setUp() {
        jdbc = mock(NamedParameterJdbcTemplate.class);
        permissions = mock(PermissionEvaluatorService.class);
        service = new OwnerSummaryService(jdbc, permissions);
        when(jdbc.queryForObject(any(String.class), any(Map.class), eq(Long.class))).thenReturn(3L);
    }

    private void grant(String action, boolean allowed) {
        when(permissions.can(any(), eq(action), any(), any()))
                .thenReturn(allowed ? PermissionDecision.allow() : PermissionDecision.deny("NO", "no"));
    }

    @Test
    void ownerSeesTotalsMoneyAndTheSetupGuide() {
        grant("LEDGER_VIEW", true);
        grant("STRUCTURE_MANAGE", true);
        when(jdbc.queryForMap(any(String.class), any(Map.class))).thenReturn(Map.of(
                "collected", new BigDecimal("1000"), "pending", new BigDecimal("200"), "overdue", new BigDecimal("50")));
        when(jdbc.queryForObject(contains("FROM app.payment"), any(Map.class), eq(BigDecimal.class)))
                .thenReturn(new BigDecimal("400"));

        var extras = service.compute(tenantId, caller, 4);

        assertThat(extras.totalStudents()).isEqualTo(3L);
        assertThat(extras.totalStaff()).isEqualTo(3L);
        assertThat(extras.money().collectedThisMonth()).isEqualByComparingTo("400");
        assertThat(extras.money().overdue()).isEqualByComparingTo("50");
        assertThat(extras.setup()).hasSize(8);
        assertThat(extras.setup()).allMatch(OwnerSummaryService.SetupStep::done);
    }

    @Test
    void aRoleWithoutLedgerAccessNeverGetsMoneyAndWithoutStructureAccessNeverGetsTheGuide() {
        grant("LEDGER_VIEW", false);
        grant("STRUCTURE_MANAGE", false);

        var extras = service.compute(tenantId, caller, 4);

        assertThat(extras.money()).isNull();
        assertThat(extras.setup()).isNull();
        assertThat(extras.totalStudents()).isEqualTo(3L);
    }

    @Test
    void oneBrokenQueryLeavesThatFigureOutButNotTheWholeDashboard() {
        grant("LEDGER_VIEW", true);
        grant("STRUCTURE_MANAGE", true);
        when(jdbc.queryForMap(any(String.class), any(Map.class))).thenThrow(new IllegalStateException("view missing"));

        var extras = service.compute(tenantId, caller, 0);

        assertThat(extras.money()).isNull();
        assertThat(extras.totalStudents()).isEqualTo(3L);
        assertThat(extras.setup()).isNotNull();
        assertThat(extras.setup().stream().filter(s -> s.key().equals("classes")).findFirst().orElseThrow().done()).isFalse();
    }
}
