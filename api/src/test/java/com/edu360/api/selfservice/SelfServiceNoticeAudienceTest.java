package com.edu360.api.selfservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.campusops.NoticeAudienceFilter;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

/**
 * FN-48 (P1 privacy): the self-service notice list must apply the notice board's audience rule, so a notice for
 * "Staff only" never reaches a student or a parent. H2 has no app.* tables, so this checks the SQL and its values.
 */
class SelfServiceNoticeAudienceTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private JdbcTemplate jdbc;
    private NoticeRepository notices;
    private SelfServiceService service;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        notices = mock(NoticeRepository.class);
        when(notices.findByIdTenantIdAndStatusOrderByCreatedAtDesc(tenant, "PUBLISHED")).thenReturn(List.of());
        service = new SelfServiceService(mock(PermissionEvaluatorService.class), mock(UserNotificationRepository.class),
                mock(UserLeaveBalanceRepository.class), mock(UserLeaveRequestRepository.class), notices);
        service.setJdbcTemplate(jdbc);
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());
    }

    private Captured run(UserType type) {
        service.getNotices(tenant, user, type);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class), args.capture());
        return new Captured(sql.getValue(), args.getValue());
    }

    private record Captured(String sql, Object[] args) {
        long marks() {
            return sql.chars().filter(c -> c == '?').count();
        }
    }

    @Test
    void studentQueryKeepsTargetRolesAndAddsTheAudienceRuleWithoutTheStaffFlag() {
        Captured c = run(UserType.STUDENT);

        assertThat(c.sql()).contains("n.tenant_id=?", "n.status='PUBLISHED'",
                "jsonb_exists(n.target_roles_json, ?)", NoticeAudienceFilter.forViewer(UserType.STUDENT, user).sql());
        assertThat(c.sql()).contains("n.audience_kind='STAFF' AND ?='STAFF'");
        // ack user, tenant, role, then the audience values: user type flag, user, user.
        assertThat(c.args()).hasSize(6);
        assertThat(c.args()[0]).isEqualTo(user);
        assertThat(c.args()[1]).isEqualTo(tenant);
        assertThat(Arrays.copyOfRange(c.args(), 3, 6)).containsExactly("STUDENT", user, user);
        assertThat(c.args()).doesNotContain("STAFF");
        assertThat(c.marks()).isEqualTo(c.args().length);
    }

    @Test
    void guardianQueryOnlyAllowsInstitutionParentsAndTheirActiveChildrensGroups() {
        Captured c = run(UserType.GUARDIAN);

        assertThat(c.sql()).contains("n.audience_kind IN ('INSTITUTION','PARENTS')", "gl.status='ACTIVE'",
                "gp.user_account_id=?", "jsonb_exists(n.target_roles_json, ?)");
        assertThat(c.sql()).doesNotContain("n.audience_kind='STAFF'");
        assertThat(c.args()).hasSize(4);
        assertThat(c.args()[3]).isEqualTo(user);
        assertThat(c.marks()).isEqualTo(c.args().length);
    }

    @Test
    void staffQueryCarriesTheStaffFlag() {
        Captured c = run(UserType.STAFF);

        assertThat(Arrays.copyOfRange(c.args(), 3, 6)).containsExactly("STAFF", user, user);
        assertThat(c.marks()).isEqualTo(c.args().length);
    }

    @Test
    void controllerPassesTheUserTypeFromTheAuthenticatedPrincipal() {
        SelfServiceController controller = new SelfServiceController(service);
        TenantPrincipal parent = new TenantPrincipal(tenant, user, UserType.GUARDIAN, "Parent", false);

        controller.getNotices(tenant, new UsernamePasswordAuthenticationToken(parent, null));

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class), eq(user), eq(tenant), anyString(), eq(user));
        assertThat(sql.getValue()).contains("n.audience_kind IN ('INSTITUTION','PARENTS')");
    }

    /** CT-16: each notice says who it was written for. */
    @Test
    @SuppressWarnings("unchecked")
    void noticesCarryTheAudienceKindAndLabel() throws Exception {
        java.sql.ResultSet row = mock(java.sql.ResultSet.class);
        when(row.getString("audience_kind")).thenReturn("SECTION");
        when(row.getString("audience_label")).thenReturn("Grade 2 B");
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenAnswer(call ->
                List.of(((RowMapper<Object>) call.getArgument(1)).mapRow(row, 0)));

        var result = service.getNotices(tenant, user, UserType.STAFF);

        assertThat(result).singleElement().satisfies(notice -> {
            assertThat(notice.audienceKind()).isEqualTo("SECTION");
            assertThat(notice.audienceLabel()).isEqualTo("Grade 2 B");
        });
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class), any(Object[].class));
        assertThat(sql.getValue()).contains("n.audience_kind", NoticeAudienceFilter.AUDIENCE_LABEL, "AS audience_label");
    }
}
