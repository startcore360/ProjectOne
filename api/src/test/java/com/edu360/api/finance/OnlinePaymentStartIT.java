package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;

/**
 * Starting an online payment on a real Postgres, with the rights of the application role edu_app. It failed there,
 * because the driver cannot bind a java.time.Instant. Rolled back.
 * No payment provider is called: the Stripe return addresses are left empty, so the service stops after it has saved
 * the payment and its instalments and before it opens a connection.
 * Run: set EDU360_T10_JDBC_URL, _USER and _PASSWORD (a superuser of a database with all migrations), then
 * mvnw -Dtest=OnlinePaymentStartIT test
 */
@EnabledIfEnvironmentVariable(named = "EDU360_T10_JDBC_URL", matches = ".+")
class OnlinePaymentStartIT {
    private final UUID tenant = UUID.randomUUID(), school = UUID.randomUUID(), staff = UUID.randomUUID(), payer = UUID.randomUUID();
    private final UUID session = UUID.randomUUID(), schoolClass = UUID.randomUUID(), section = UUID.randomUUID(), head = UUID.randomUUID();
    private final UUID policy = UUID.randomUUID(), structure = UUID.randomUUID(), profile = UUID.randomUUID(), enrollment = UUID.randomUUID();
    private final LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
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
        for (UUID account : List.of(staff, payer)) {
            jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,?,'Person',?,'ACTIVE',?,?)",
                    tenant, account, account.equals(staff) ? "STAFF" : "STUDENT", account + "@example.test", staff, staff);
        }
        jdbc.update("INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,status,created_by,updated_by) VALUES (?,?,'SCHOOL','SCH01','School','DRAFT',?,?)",
                tenant, school, staff, staff);
        jdbc.update("INSERT INTO app.academic_session(tenant_id,academic_session_id,institution_id,session_label,start_date,end_date,academic_year,status,created_by,updated_by) VALUES (?,?,?,'Year',?,?,?,'ACTIVE',?,?)",
                tenant, session, school, today.minusMonths(6), today.plusMonths(5), today.getYear(), staff, staff);
        jdbc.update("INSERT INTO app.school_class(tenant_id,class_id,institution_id,display_order,class_name,created_by,updated_by) VALUES (?,?,?,8,'Class 8',?,?)",
                tenant, schoolClass, school, staff, staff);
        jdbc.update("INSERT INTO app.section(tenant_id,section_id,institution_id,academic_session_id,class_id,section_name,created_by,updated_by) VALUES (?,?,?,?,?,'A',?,?)",
                tenant, section, school, session, schoolClass, staff, staff);
        liveFeeStructure();
        jdbc.update("INSERT INTO app.student_profile(tenant_id,student_profile_id,institution_id,user_account_id,student_code,full_name,created_by,updated_by) VALUES (?,?,?,?,'S-1','Student',?,?)",
                tenant, profile, school, payer, staff, staff);
        jdbc.update("INSERT INTO app.student_enrollment(tenant_id,enrollment_id,student_profile_id,institution_id,academic_session_id,section_id,started_on,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?)",
                tenant, enrollment, profile, school, session, section, today.minusMonths(5), staff, staff);
    }

    @AfterEach
    void undoEverything() throws Exception {
        connection.rollback();
        connection.close();
    }

    @Test
    void aStartedPaymentIsSavedAndExpiresAfterFifteenMinutes() {
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        jdbc.execute("SET LOCAL ROLE edu_app");
        new FeeAssignmentService(named, permissions, audit).assign(tenant,
                new TenantPrincipal(tenant, staff, UserType.STAFF, "Accountant", false), structure,
                new FeeAssignmentService.FeeAssignmentRequest(List.of(enrollment)));
        UUID account = jdbc.queryForObject("SELECT student_fee_account_id FROM app.student_fee_account WHERE student_profile_id=?", UUID.class, profile);
        UUID installment = jdbc.queryForObject("SELECT student_installment_id FROM app.student_installment WHERE student_fee_account_id=?", UUID.class, account);
        PaymentGatewayCredentialsResolver credentials = mock(PaymentGatewayCredentialsResolver.class);
        when(credentials.resolve(tenant, school)).thenReturn(new PaymentGatewayCredentialsResolver.PaymentGatewayCredentials(
                null, null, null, "not-a-real-key", "not-a-real-key"));
        OnlinePaymentCheckoutService checkout = new OnlinePaymentCheckoutService(named, permissions, credentials, audit);

        Instant before = Instant.now();
        assertThatThrownBy(() -> checkout.start(tenant, new TenantPrincipal(tenant, payer, UserType.STUDENT, "Student", false),
                new OnlinePaymentCheckoutService.CheckoutRequest(account, List.of(installment), "STRIPE", "request-key-1")))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("return URLs must be configured");

        assertThat(jdbc.queryForObject("SELECT expires_at FROM app.payment WHERE request_key='request-key-1' AND status='STARTED' AND quoted_amount=300",
                OffsetDateTime.class).toInstant()).isBetween(before.plusSeconds(899), Instant.now().plusSeconds(901));
        assertThat(jdbc.queryForObject("SELECT quoted_net_due FROM app.payment_intent_item WHERE student_installment_id=?", BigDecimal.class, installment))
                .isEqualByComparingTo("300");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app.gateway_order", Integer.class)).isZero();
    }

    private void liveFeeStructure() {
        jdbc.update("INSERT INTO app.fee_policy(tenant_id,fee_policy_id,owner_kind,institution_id,version_no,policy_name,status,published_by,published_at,effective_from,created_by,updated_by) VALUES (?,?,'PRINCIPAL',?,1,'Policy','PUBLISHED',?,now(),?,?,?)",
                tenant, policy, school, staff, today.minusMonths(6), staff, staff);
        jdbc.update("INSERT INTO app.fee_head(tenant_id,fee_head_id,fee_head_code,fee_head_name,category,created_by,updated_by) VALUES (?,?,'TUITION','Tuition','ACADEMIC',?,?)",
                tenant, head, staff, staff);
        jdbc.update("INSERT INTO app.fee_head_rule(tenant_id,fee_head_rule_id,fee_policy_id,fee_head_id,min_amount,max_amount,created_by,updated_by) VALUES (?,?,?,?,0,99999,?,?)",
                tenant, UUID.randomUUID(), policy, head, staff, staff);
        jdbc.update("INSERT INTO app.fee_structure(tenant_id,fee_structure_id,institution_id,academic_session_id,class_id,fee_policy_id,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)",
                tenant, structure, school, session, schoolClass, policy, staff, staff);
        jdbc.update("INSERT INTO app.fee_structure_line(tenant_id,fee_structure_line_id,institution_id,fee_structure_id,fee_head_id,amount,created_by,updated_by) VALUES (?,?,?,?,?,300,?,?)",
                tenant, UUID.randomUUID(), school, structure, head, staff, staff);
        jdbc.update("INSERT INTO app.fee_structure_installment(tenant_id,installment_template_id,institution_id,fee_structure_id,installment_no,due_date,amount,created_by,updated_by) VALUES (?,?,?,?,1,?,300,?,?)",
                tenant, UUID.randomUUID(), school, structure, today.plusMonths(1), staff, staff);
        UUID approval = UUID.randomUUID();
        jdbc.update("INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,requested_by_user_id,requester_active_role,created_by,updated_by) VALUES (?,?,?,'FEE_STRUCTURE','FEE_STRUCTURE',?,?,'ACCOUNTANT',?,?)",
                tenant, approval, school, structure, staff, staff, staff);
        jdbc.update("UPDATE app.fee_structure SET status='PENDING_APPROVAL',approval_request_id=? WHERE fee_structure_id=?", approval, structure);
        jdbc.update("UPDATE app.fee_structure SET status='LIVE' WHERE fee_structure_id=?", structure);
    }
}
