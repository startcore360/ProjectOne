package com.edu360.api.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.institution.AcademicCalendarEventRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;

/**
 * Proposing an event on a real Postgres, with the rights of the application role edu_app. It failed there, because the
 * driver cannot bind a java.time.Instant, and with a registration form because that was sent as text. Rolled back.
 * Run: set EDU360_T10_JDBC_URL, _USER and _PASSWORD (a superuser of a database with all migrations), then
 * mvnw -Dtest=EventProposalIT test
 */
@EnabledIfEnvironmentVariable(named = "EDU360_T10_JDBC_URL", matches = ".+")
class EventProposalIT {
    private final UUID tenant = UUID.randomUUID(), school = UUID.randomUUID(), staff = UUID.randomUUID();
    private Connection connection;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection(System.getenv("EDU360_T10_JDBC_URL"),
                System.getenv("EDU360_T10_JDBC_USER"), System.getenv("EDU360_T10_JDBC_PASSWORD"));
        connection.setAutoCommit(false);
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        jdbc.queryForList("SELECT set_config('app.tenant_id',?,true),set_config('app.institution_scope','LIST',true),set_config('app.institution_ids',?,true)",
                tenant.toString(), school.toString());
        jdbc.update("INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES (?,'STANDALONE_SCHOOL')", tenant);
        jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,'STAFF','Staff',?,'ACTIVE',?,?)",
                tenant, staff, staff + "@example.test", staff, staff);
        jdbc.update("INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,status,activated_at,created_by,updated_by) VALUES (?,?,'SCHOOL','SCH01','School','ACTIVE',now(),?,?)",
                tenant, school, staff, staff);
        TenantContext.set(tenant, IsolationMode.SHARED, null, "LIST", Set.of(school), "CLASS_TEACHER", ScopeType.INSTITUTION);
    }

    @AfterEach
    void undoEverything() throws Exception {
        TenantContext.clear();
        connection.rollback();
        connection.close();
    }

    @Test
    void aProposedEventIsSavedWithItsStartAndEndAndWaitsForApproval() {
        CommunityService community = new CommunityService(jdbc, mock(CommunityAudienceResolver.class),
                mock(PermissionEvaluatorService.class), mock(AuditLogService.class), mock(AcademicCalendarEventRepository.class));
        Instant starts = Instant.parse("2027-02-10T04:30:00Z"), ends = Instant.parse("2027-02-10T07:15:00Z");
        jdbc.execute("SET LOCAL ROLE edu_app");
        UUID event = community.proposeEvent(new RbacPrincipal(tenant, staff), new CommunityService.EventCommand(
                school, "Science day", "Projects of all classes", starts, ends, "Main hall", "INSTITUTION", null, 100, null, null));
        assertThat(time("starts_at", event)).isEqualTo(starts);
        assertThat(time("ends_at", event)).isEqualTo(ends);
        assertThat(jdbc.queryForObject("SELECT status FROM app.event WHERE community_event_id=?", String.class, event)).isEqualTo("PENDING_APPROVAL");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app.approval_step s JOIN app.approval_request r USING (tenant_id,approval_request_id) WHERE r.subject_id=? AND s.decision='PENDING'",
                Integer.class, event)).isEqualTo(1);
    }

    @Test
    void aProposedEventKeepsItsRegistrationForm() {
        CommunityService community = new CommunityService(jdbc, mock(CommunityAudienceResolver.class),
                mock(PermissionEvaluatorService.class), mock(AuditLogService.class), mock(AcademicCalendarEventRepository.class));
        jdbc.execute("SET LOCAL ROLE edu_app");
        UUID event = community.proposeEvent(new RbacPrincipal(tenant, staff), new CommunityService.EventCommand(
                school, "Science day", null, Instant.parse("2027-02-10T04:30:00Z"), Instant.parse("2027-02-10T07:15:00Z"),
                "Main hall", "INSTITUTION", null, null, null, Map.of("question", "Which project?")));
        assertThat(jdbc.queryForObject("SELECT registration_form->>'question' FROM app.event WHERE community_event_id=?", String.class, event))
                .isEqualTo("Which project?");
    }

    private Instant time(String column, UUID event) {
        return jdbc.queryForObject("SELECT " + column + " FROM app.event WHERE community_event_id=?", OffsetDateTime.class, event).toInstant();
    }
}
