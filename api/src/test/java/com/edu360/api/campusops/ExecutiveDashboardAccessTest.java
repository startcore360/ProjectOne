package com.edu360.api.campusops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.RbacTestWorld;
import com.edu360.api.rbac.ScopeType;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * BUG-03: the executive dashboard shows whole-school figures, so only the roles D3 gives
 * USAGE_ANALYTICS_VIEW may read it. Holding REPORTS_VIEW (own-scope reports) is not enough.
 * Role grants come from sql/05_ref_data.sql through {@link RbacTestWorld}.
 */
class ExecutiveDashboardAccessTest {
    private final RbacTestWorld world = new RbacTestWorld();
    private final UUID institution = UUID.randomUUID();
    private final JdbcTemplate tenantJdbc = mock(JdbcTemplate.class);
    private ObjectProvider<DataSource> reportDataSource;
    private ExecutiveAnalyticsService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        reportDataSource = mock(ObjectProvider.class);
        when(reportDataSource.getIfAvailable()).thenReturn(null);
        service = new ExecutiveAnalyticsService(reportDataSource, world.evaluator, tenantJdbc);
    }

    @AfterEach
    void tearDown() {
        world.signOut();
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLASS_TEACHER", "SUBJECT_TEACHER", "SCHOOL_ACCOUNTANT", "SCHOOL_LIBRARIAN",
            "VICE_PRINCIPAL_SCHOOL", "PROFESSOR", "HEAD_OF_DEPARTMENT"})
    void rolesWithOnlyOwnScopeReportsAreRefusedBeforeAnyDataIsRead(String role) {
        assertThat(RbacTestWorld.standardRoleHolds(role, "REPORTS_VIEW")).isTrue();
        assertThatThrownBy(() -> open(role, ScopeType.INSTITUTION)).isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(tenantJdbc);
    }

    /** No reporting connection exists in this test, so getting that error proves the access check passed. */
    @ParameterizedTest
    @ValueSource(strings = {"SCHOOL_ADMIN", "SCHOOL_PRINCIPAL", "COLLEGE_ADMIN", "PRINCIPAL_COLLEGE"})
    void institutionLeadershipPassesTheAccessCheck(String role) {
        assertThatThrownBy(() -> open(role, ScopeType.INSTITUTION))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("not switched on");
    }

    @ParameterizedTest
    @ValueSource(strings = {"MANAGEMENT", "VICE_CHANCELLOR", "UNIVERSITY_ADMIN"})
    void tenantLeadershipPassesTheAccessCheck(String role) {
        assertThatThrownBy(() -> open(role, ScopeType.TENANT))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("not switched on");
    }

    private void open(String role, ScopeType scope) {
        UUID user = world.user("Test " + role);
        world.assign(user, role, scope, scope == ScopeType.TENANT ? null : institution, null);
        world.signIn(user);
        service.dashboard(world.tenantId, new TenantPrincipal(world.tenantId, user, UserType.STAFF, role, false),
                institution, null, null);
    }
}
