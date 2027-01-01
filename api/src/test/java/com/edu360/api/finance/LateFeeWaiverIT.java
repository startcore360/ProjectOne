package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

import com.edu360.api.academic.PromotionRunRepository;
import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalRouting;
import com.edu360.api.approval.ApprovalScopeResolver;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.approval.DelegationRepository;
import com.edu360.api.approval.StandaloneCollegeApprovals;
import com.edu360.api.approval.StandaloneSchoolApprovals;
import com.edu360.api.approval.dto.DecideApprovalRequestDto;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.SelfApprovalForbiddenException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.finance.LateFeeRuleService.Mode;
import com.edu360.api.finance.LateFeeRuleService.Phase;
import com.edu360.api.finance.LateFeeRuleService.RuleInput;
import com.edu360.api.finance.LateFeeWaiverService.WaiverInput;
import com.edu360.api.guardian.StudentGuardianLinkRepository;
import com.edu360.api.identity.UserType;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.institution.LeaveApproverSettingRepository;
import com.edu360.api.institution.StaffAssignmentRepository;
import com.edu360.api.institution.StaffProfileRepository;
import com.edu360.api.rbac.ActionCatalogRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RoleActionRepository;
import com.edu360.api.rbac.RoleDefinitionRepository;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.UserRoleAssignmentRepository;
import com.edu360.api.rolldown.RoleRolldownDefaultRepository;
import com.edu360.api.rolldown.RoleRolldownOverrideRepository;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.StandaloneCollegePolicy;
import com.edu360.api.tenant.StandaloneSchoolPolicy;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.time.TenantClock;

import jakarta.persistence.EntityManager;

/**
 * Late fee rules, the nightly fine and the waiver on a real Postgres (UD-60, UD-63).
 *
 * The approval engine, its repositories, the permission check and the grants are the real ones. Test data is written by
 * the login user; every service call runs as edu_app with row security on. One transaction, rolled back
 * (the test with two approvers saves its data and removes it again).
 * Run: set EDU360_T10_JDBC_URL, _USER and _PASSWORD (a superuser of a database with all migrations), then
 * mvnw -Dtest=LateFeeWaiverIT test
 */
@EnabledIfEnvironmentVariable(named = "EDU360_T10_JDBC_URL", matches = ".+")
class LateFeeWaiverIT {
    private static final LocalDate JAN_1 = LocalDate.of(2027, 1, 1), JAN_10 = LocalDate.of(2027, 1, 10);

    private final UUID tenant = UUID.randomUUID(), office = UUID.randomUUID(), school = UUID.randomUUID(), other = UUID.randomUUID();
    private final LocalDate today = LocalDate.now(TenantClock.DEFAULT_ZONE);
    private Connection connection;
    private JdbcTemplate jdbc;
    private EntityManager em;
    private LocalContainerEntityManagerFactoryBean factoryBean;
    private LateFeeCalculationService nightly;
    private LateFeeRuleService rules;
    private LateFeeWaiverService waivers;
    private LateFeeWaiverApprovalOutcomeHandler handler;
    private OfflinePaymentService payments;
    private ApprovalInboxService inbox;
    private UUID session, account, assignment, feeHead;
    private int number;

    private record Actor(UUID user, TenantPrincipal principal, String role, UUID assignment, ScopeType scope) {}

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection(System.getenv("EDU360_T10_JDBC_URL"),
                System.getenv("EDU360_T10_JDBC_USER"), System.getenv("EDU360_T10_JDBC_PASSWORD"));
        connection.setAutoCommit(false);
        SingleConnectionDataSource source = new SingleConnectionDataSource(connection, true);
        jdbc = new JdbcTemplate(source);
        factoryBean = new LocalContainerEntityManagerFactoryBean();
        factoryBean.setDataSource(source);
        factoryBean.setPackagesToScan("com.edu360.api");
        factoryBean.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factoryBean.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "none",
                "hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl"));
        factoryBean.afterPropertiesSet();
        em = factoryBean.getObject().createEntityManager();
        em.getTransaction().begin();
        JpaRepositoryFactory repositories = new JpaRepositoryFactory(em);
        UserRoleAssignmentRepository held = repositories.getRepository(UserRoleAssignmentRepository.class);
        RoleDefinitionRepository roles = repositories.getRepository(RoleDefinitionRepository.class);
        InstitutionRepository institutions = repositories.getRepository(InstitutionRepository.class);
        ApprovalRequestRepository requests = repositories.getRepository(ApprovalRequestRepository.class);
        ApprovalStepRepository steps = repositories.getRepository(ApprovalStepRepository.class);
        AuditLogService audit = mock(AuditLogService.class);
        PermissionEvaluatorService permissions = new PermissionEvaluatorService(repositories.getRepository(ActionCatalogRepository.class),
                held, repositories.getRepository(RoleActionRepository.class), roles, null);
        ApprovalRouting routing = new ApprovalRouting(repositories.getRepository(DelegationRepository.class), permissions, roles, held,
                repositories.getRepository(RoleRolldownOverrideRepository.class),
                repositories.getRepository(RoleRolldownDefaultRepository.class), institutions);
        ApprovalScopeResolver scopes = new ApprovalScopeResolver(permissions, repositories.getRepository(StaffProfileRepository.class),
                repositories.getRepository(StaffAssignmentRepository.class));
        scopes.setDataSource(source);
        inbox = new ApprovalInboxService(requests, steps, audit, repositories.getRepository(StudentGuardianLinkRepository.class),
                institutions, repositories.getRepository(PromotionRunRepository.class), permissions, routing,
                repositories.getRepository(LeaveApproverSettingRepository.class), scopes);
        inbox.setDataSource(source);
        TenantRepository tenants = mock(TenantRepository.class);
        when(tenants.findById(tenant)).thenAnswer(call -> {
            Tenant row = mock(Tenant.class);
            String type = jdbc.queryForObject("SELECT tenant_type FROM app.tenant_local WHERE tenant_id=?", String.class, tenant);
            when(row.getTenantType()).thenReturn(type);
            return Optional.of(row);
        });
        StandaloneSchoolPolicy schoolPolicy = new StandaloneSchoolPolicy(tenants);
        StandaloneCollegePolicy collegePolicy = new StandaloneCollegePolicy(tenants);
        routing.setStandaloneSchoolPolicy(schoolPolicy);
        routing.setStandaloneCollegePolicy(collegePolicy);
        StandaloneSchoolApprovals ladder = new StandaloneSchoolApprovals(schoolPolicy, routing);
        ladder.setDataSource(source);
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        TenantClock clock = new TenantClock(source);
        LateFeeAccess access = new LateFeeAccess(named, permissions);
        nightly = new LateFeeCalculationService(named);
        rules = new LateFeeRuleService(named, access, audit, clock);
        waivers = new LateFeeWaiverService(named, access, requests, ladder,
                new StandaloneCollegeApprovals(collegePolicy, routing, ladder), audit);
        handler = new LateFeeWaiverApprovalOutcomeHandler(named, audit, clock);
        payments = new OfflinePaymentService(named, permissions, audit, mock(InstallmentSettlementPort.class));
        inbox.setOutcomeHandlers(List.of(handler));
    }

    @AfterEach
    void undoEverything() throws Exception {
        TenantContext.clear();
        try {
            em.getTransaction().rollback();
            em.close();
            factoryBean.destroy();
        } finally {
            connection.rollback();
            connection.close();
        }
    }

    // ---------------------------------------------------------------- which dues are fined, and how much

    @Test
    void onlyDuesOnOrAfterTheStartDateAreFined() {
        seed("STANDALONE_SCHOOL");
        rule(JAN_10, 0, "FLAT_DAILY", "10", null);
        UUID before = due(JAN_10.minusDays(1), "1000"), onStart = due(JAN_10, "1000"), after = due(JAN_10.plusDays(1), "1000");
        night(JAN_10.plusDays(10));
        assertThat(fine(before)).isEqualByComparingTo("0");
        assertThat(fine(onStart)).isEqualByComparingTo("100");
        assertThat(fine(after)).isEqualByComparingTo("90");
    }

    @Test
    void freeDaysCapSecondRunAndMissedNights() {
        seed("STANDALONE_SCHOOL");
        rule(JAN_1, 5, "FLAT_DAILY", "10", "75");
        UUID due = due(JAN_10, "1000");
        assertThat(night(JAN_10.plusDays(5))).isZero();
        assertThat(night(JAN_10.plusDays(6))).isEqualTo(1);
        assertThat(night(JAN_10.plusDays(6))).isZero();
        assertThat(fine(due)).isEqualByComparingTo("10");
        // Three nights missed: the next run charges them together.
        night(JAN_10.plusDays(10));
        assertThat(fine(due)).isEqualByComparingTo("50");
        night(JAN_10.plusDays(40));
        assertThat(fine(due)).isEqualByComparingTo("75");
        assertThat(night(JAN_10.plusDays(41))).isZero();
    }

    @Test
    void percentCountsMonthsAcrossMonthEndAndLeapDayAndUsesTheFeeAfterDiscount() {
        seed("STANDALONE_SCHOOL");
        rule(LocalDate.of(2028, 1, 1), 0, "PERCENTAGE_MONTHLY", "2", null);
        UUID monthEnd = due(LocalDate.of(2028, 1, 31), "1000"), leapDay = due(LocalDate.of(2028, 2, 29), "1000");
        UUID discounted = due(LocalDate.of(2028, 1, 31), "1000"), free = due(LocalDate.of(2028, 1, 31), "1000");
        discount(discounted, "CONCESSION", "400");
        discount(free, "SCHOLARSHIP", "1000");
        night(LocalDate.of(2028, 2, 1));
        assertThat(fine(monthEnd)).isEqualByComparingTo("20");
        assertThat(fine(discounted)).isEqualByComparingTo("12");
        night(LocalDate.of(2028, 2, 29));
        assertThat(fine(monthEnd)).isEqualByComparingTo("20");
        assertThat(fine(leapDay)).isEqualByComparingTo("0");
        night(LocalDate.of(2028, 3, 1));
        assertThat(fine(monthEnd)).isEqualByComparingTo("40");
        assertThat(fine(leapDay)).isEqualByComparingTo("20");
        assertThat(fine(free)).isEqualByComparingTo("0");
    }

    @Test
    void anInstalmentKeepsTheRuleOfItsDueDate() {
        seed("STANDALONE_SCHOOL");
        rule(JAN_1, 0, "FLAT_DAILY", "10", null);
        UUID old = due(JAN_10, "1000");
        night(JAN_10.plusDays(5));
        rule(JAN_10.plusDays(6), 0, "FLAT_DAILY", "100", null);
        UUID fresh = due(JAN_10.plusDays(6), "1000");
        night(JAN_10.plusDays(8));
        assertThat(fine(old)).isEqualByComparingTo("80");
        assertThat(fine(fresh)).isEqualByComparingTo("200");
        // No late fee from a date on: older dues still run under their own rule.
        rule(JAN_10.plusDays(9), 0, "NONE", "0", null);
        UUID none = due(JAN_10.plusDays(9), "1000");
        night(JAN_10.plusDays(20));
        assertThat(fine(none)).isEqualByComparingTo("0");
        assertThat(fine(old)).isEqualByComparingTo("200");
    }

    @Test
    void aStoppedRuleAddsNothingAndOneStoppedBeforeItsStartNeverCounted() {
        seed("STANDALONE_SCHOOL");
        rule(JAN_1, 0, "FLAT_DAILY", "10", null);
        UUID stopped = rule(JAN_10, 0, "FLAT_DAILY", "50", null);
        UUID due = due(JAN_10, "1000");
        night(JAN_10.plusDays(1));
        assertThat(fine(due)).isEqualByComparingTo("50");
        stop(stopped, JAN_10.plusDays(1));
        night(JAN_10.plusDays(30));
        assertThat(fine(due)).isEqualByComparingTo("50");

        UUID never = rule(JAN_10.plusDays(5), 0, "FLAT_DAILY", "70", null);
        stop(never, JAN_10.plusDays(4));
        UUID again = rule(JAN_10.plusDays(5), 0, "FLAT_DAILY", "20", null);
        UUID later = due(JAN_10.plusDays(5), "1000");
        night(JAN_10.plusDays(31));
        assertThat(fine(later)).isEqualByComparingTo("520");
        assertThat(again).isNotEqualTo(never);
    }

    @Test
    void aLockedMonthALibraryFineAndAnOpenOnlinePaymentAreNotFined() {
        seed("STANDALONE_SCHOOL");
        rule(JAN_1, 0, "FLAT_DAILY", "10", null);
        UUID due = due(JAN_10, "1000"), library = due(JAN_10, "50"), paying = due(JAN_10, "1000");
        ledger(library, "CHARGE", "50", "Library fine charge", "fee_head_id", feeHead);
        UUID payment = openPayment(paying);
        lock(JAN_1);
        assertThat(night(JAN_10.plusDays(3))).isZero();
        jdbc.update("DELETE FROM app.financial_period_lock WHERE tenant_id=?", tenant);
        night(JAN_10.plusDays(4));
        assertThat(fine(due)).isEqualByComparingTo("40");
        assertThat(fine(library)).isEqualByComparingTo("0");
        assertThat(fine(paying)).isEqualByComparingTo("0");
        // The family did not finish the payment: the next night catches up.
        jdbc.update("UPDATE app.payment SET expires_at=now()-interval '1 minute' WHERE payment_id=?", payment);
        night(JAN_10.plusDays(5));
        assertThat(fine(paying)).isEqualByComparingTo("50");
    }

    // ---------------------------------------------------------------- rules

    @Test
    void theAccountantAddsAndStopsRulesOfTheirOwnInstitutionOnly() {
        seed("STANDALONE_SCHOOL");
        Actor accountant = accountant(), principal = principal();
        asApplication();
        RuleInput input = new RuleInput(school, 2, Mode.FLAT_DAILY, new BigDecimal("10"), new BigDecimal("500"), today);
        LateFeeRuleService.Rule rule = as(accountant, () -> rules.create(tenant, accountant.principal(), input));
        assertThat(rule.phase()).isEqualTo(Phase.CURRENT);
        savepoint(() -> assertThatThrownBy(() -> as(accountant, () -> rules.create(tenant, accountant.principal(), input)))
                .isInstanceOf(DuplicateResourceException.class));
        denied(() -> as(principal, () -> rules.retire(tenant, principal.principal(), rule.id())));
        denied(() -> as(accountant, () -> rules.create(tenant, accountant.principal(),
                new RuleInput(other, 0, Mode.NONE, null, null, today))));
        denied(() -> as(accountant, () -> rules.list(tenant, accountant.principal(), other)));
        assertThat(as(accountant, () -> rules.retire(tenant, accountant.principal(), rule.id())).phase()).isEqualTo(Phase.STOPPED);
        refused("LATE_FEE_RULE_STOPPED", () -> as(accountant, () -> rules.retire(tenant, accountant.principal(), rule.id())));
        assertThat(as(accountant, () -> rules.create(tenant, accountant.principal(), input)).phase()).isEqualTo(Phase.CURRENT);
    }

    // ---------------------------------------------------------------- waivers

    @Test
    void oneApprovalWaivesEveryDayAndTheNextNightDoesNotChargeItAgain() {
        seed("STANDALONE_SCHOOL");
        Actor accountant = accountant(), principal = principal();
        Actor owner = person("MANAGEMENT", ScopeType.TENANT, null);
        rule(JAN_1, 0, "FLAT_DAILY", "10", "60");
        UUID due = due(JAN_10, "1000");
        for (int day = 1; day <= 3; day++) night(JAN_10.plusDays(day));
        asApplication();
        assertThat(as(accountant, () -> waivers.listFines(tenant, accountant.principal(), school, "stu"))).singleElement()
                .satisfies(row -> assertThat((BigDecimal) row.get("fineAmount")).isEqualByComparingTo("30"));
        Map<String, Object> asked = ask(accountant, due);
        assertThat((BigDecimal) asked.get("amount")).isEqualByComparingTo("30");
        assertThat(String.valueOf(asked.get("approvalChain"))).startsWith("the Principal");
        refused("LATE_FEE_WAIVER_WAITING", () -> ask(accountant, due));
        UUID request = (UUID) asked.get("approvalRequestId");
        assertThat(count("FROM app.approval_request WHERE tenant_id=?", tenant)).isEqualTo(1);
        denied(() -> decide(accountant, request, "APPROVED"));
        assertThat(as(principal, () -> inbox.listPendingApprovals(tenant, principal.principal())).items()).singleElement()
                .satisfies(item -> assertThat(item.subjectDisplay()).contains("Late fee waiver", "Student", "Rs 30.00", "Hospital"));

        // The fine grows while the request waits: the new day is not part of it.
        asOwner();
        night(JAN_10.plusDays(4));
        asApplication();
        approveAll(request, principal, owner);
        assertThat(netDue(due)).isEqualByComparingTo("1010");
        assertThat(waiverStatus()).containsExactly("APPROVED");
        asOwner();
        assertThat(night(JAN_10.plusDays(4))).isZero();
        assertThat(netDue(due)).isEqualByComparingTo("1010");
        // Still unpaid: new days add a fine, and the waived days count towards the maximum of 60.
        night(JAN_10.plusDays(20));
        assertThat(netDue(due)).isEqualByComparingTo("1030");
        asApplication();
        // The second of two approvers at the same moment finds it decided.
        refused("LATE_FEE_WAIVER_NOT_PENDING", () -> as(principal, () -> { handler.apply(tenant, stored(request), true, principal.user()); return null; }));
        // Only what is not waived yet can be asked for again.
        assertThat((BigDecimal) ask(accountant, due).get("amount")).isEqualByComparingTo("30");
    }

    @Test
    void aRejectedOrWithdrawnRequestKeepsTheFineAndCanBeAskedAgain() {
        seed("STANDALONE_SCHOOL");
        Actor accountant = accountant(), principal = principal();
        rule(JAN_1, 0, "FLAT_DAILY", "10", null);
        UUID due = due(JAN_10, "1000");
        refusedAsApplication("LATE_FEE_WAIVER_NOTHING", accountant, due);
        night(JAN_10.plusDays(2));
        asApplication();
        UUID first = (UUID) ask(accountant, due).get("approvalRequestId");
        decide(principal, first, "REJECTED");
        assertThat(netDue(due)).isEqualByComparingTo("1020");
        UUID second = (UUID) ask(accountant, due).get("approvalRequestId");
        as(accountant, () -> inbox.cancelRequest(tenant, second, accountant.principal()));
        assertThat(waiverStatus()).containsExactlyInAnyOrder("REJECTED", "CANCELLED");
        ask(accountant, due);
        assertThat(as(principal, () -> waivers.listWaivers(tenant, principal.principal(), school))).hasSize(3)
                .anySatisfy(row -> assertThat(row).containsEntry("status", "REJECTED").containsEntry("decisionRemark", "Not now"));
    }

    @Test
    void whatChangedWhileTheRequestWaited() {
        seed("STANDALONE_SCHOOL");
        Actor accountant = accountant(), principal = principal();
        rule(JAN_1, 0, "FLAT_DAILY", "10", null);
        UUID paid = due(JAN_10, "1000"), paying = due(JAN_10, "1000"), discounted = due(JAN_10, "1000"), locked = due(JAN_10, "1000");
        night(JAN_10.plusDays(2));
        asApplication();
        UUID paidRequest = (UUID) ask(accountant, paid).get("approvalRequestId");
        UUID payingRequest = (UUID) ask(accountant, paying).get("approvalRequestId");
        UUID discountedRequest = (UUID) ask(accountant, discounted).get("approvalRequestId");
        UUID lockedRequest = (UUID) ask(accountant, locked).get("approvalRequestId");

        as(accountant, () -> payments.record(tenant, accountant.principal(), new OfflinePaymentService.OfflinePaymentRequest(
                account, List.of(paid), "CASH", new BigDecimal("1020.00"), "it-" + UUID.randomUUID(), null, null, null)));
        refused("LATE_FEE_WAIVER_NOT_OPEN", () -> decide(principal, paidRequest, "APPROVED"));
        assertThat(as(principal, () -> inbox.listPendingApprovals(tenant, principal.principal())).items())
                .anySatisfy(item -> assertThat(item.subjectDisplay()).contains("can only be rejected"));
        decide(principal, paidRequest, "REJECTED");
        refused("LATE_FEE_WAIVER_NOT_OPEN", () -> ask(accountant, paid));

        asOwner();
        UUID payment = openPayment(paying);
        discount(discounted, "CONCESSION", "1000");
        discount(discounted, "SCHOLARSHIP", "15");
        asApplication();
        refused("LATE_FEE_WAIVER_PAYMENT_OPEN", () -> decide(principal, payingRequest, "APPROVED"));
        refused("LATE_FEE_WAIVER_EXCEEDS_DUE", () -> decide(principal, discountedRequest, "APPROVED"));
        asOwner();
        jdbc.update("UPDATE app.payment SET expires_at=now()-interval '1 minute' WHERE payment_id=?", payment);
        lock(today.withDayOfMonth(1));
        asApplication();
        refused("PERIOD_LOCKED", () -> decide(principal, lockedRequest, "APPROVED"));
        asOwner();
        jdbc.update("DELETE FROM app.financial_period_lock WHERE tenant_id=?", tenant);
        asApplication();
        decide(principal, payingRequest, "APPROVED");
        decide(principal, lockedRequest, "APPROVED");
        assertThat(netDue(paying)).isEqualByComparingTo("1000");
        assertThat(netDue(locked)).isEqualByComparingTo("1000");
    }

    @Test
    void inAUniversityManagementDecidesThenTheTrusteesThenThePrincipal() {
        seed("UNIVERSITY_GROUP");
        Actor accountant = accountant(), principal = principal();
        rule(JAN_1, 0, "FLAT_DAILY", "10", null);
        List<UUID> dues = new ArrayList<>();
        for (int i = 0; i < 3; i++) dues.add(due(JAN_10, "1000"));
        night(JAN_10.plusDays(2));
        asApplication();
        // Nobody holds Management or the Trustees: it rolls down to the Principal.
        decide(principal, (UUID) ask(accountant, dues.get(0)).get("approvalRequestId"), "APPROVED");
        asOwner();
        Actor trustee = person("GOVERNING_BODY_APPROVER", ScopeType.TENANT, null);
        asApplication();
        UUID second = (UUID) ask(accountant, dues.get(1)).get("approvalRequestId");
        denied(() -> decide(principal, second, "APPROVED"));
        decide(trustee, second, "APPROVED");
        asOwner();
        Actor management = person("MANAGEMENT", ScopeType.TENANT, null);
        asApplication();
        UUID third = (UUID) ask(accountant, dues.get(2)).get("approvalRequestId");
        denied(() -> decide(principal, third, "APPROVED"));
        denied(() -> decide(trustee, third, "APPROVED"));
        decide(management, third, "APPROVED");
        for (UUID due : dues) assertThat(netDue(due)).isEqualByComparingTo("1000");
    }

    @Test
    void anotherInstitutionsFineLooksMissing() {
        seed("UNIVERSITY_GROUP");
        Actor accountant = accountant();
        rule(JAN_1, 0, "FLAT_DAILY", "10", null);
        UUID due = due(JAN_10, "1000");
        night(JAN_10.plusDays(2));
        jdbc.update("UPDATE app.user_role_assignment SET institution_id=? WHERE user_role_assignment_id=?", other, accountant.assignment());
        asApplication();
        assertThatThrownBy(() -> as(accountant, other, () -> waivers.request(tenant, accountant.principal(), new WaiverInput(due, "x"))))
                .isInstanceOf(ResourceNotFoundException.class);
        denied(() -> as(accountant, other, () -> waivers.listFines(tenant, accountant.principal(), school, null)));
        assertThat(as(accountant, other, () -> waivers.listFines(tenant, accountant.principal(), other, null))).isEmpty();
    }

    /** The only test that saves its data: two connections must see it. It is removed again at the end. */
    @Test
    void ofTwoApproversAtTheSameMomentOnlyOneCounts() throws Exception {
        seed("STANDALONE_SCHOOL");
        Actor accountant = accountant(), principal = principal();
        rule(JAN_1, 0, "FLAT_DAILY", "10", null);
        UUID due = due(JAN_10, "1000");
        night(JAN_10.plusDays(1));
        night(JAN_10.plusDays(2));
        asApplication();
        UUID request = (UUID) ask(accountant, due).get("approvalRequestId");
        ApprovalRequest waiting = stored(request);
        em.getTransaction().commit();
        em.getTransaction().begin();
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try (Connection first = approver(); Connection second = approver()) {
            int blocked = new JdbcTemplate(new SingleConnectionDataSource(second, true)).queryForObject("SELECT pg_backend_pid()", Integer.class);
            handlerOn(first).apply(tenant, waiting, true, principal.user());
            Future<?> late = pool.submit(() -> handlerOn(second).apply(tenant, waiting, true, principal.user()));
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            while (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT cardinality(pg_blocking_pids(?)) > 0", Boolean.class, blocked))) {
                assertThat(System.nanoTime()).as("the second approver waits for the first").isLessThan(end);
                Thread.sleep(50);
            }
            first.commit();
            assertThatThrownBy(() -> late.get(60, TimeUnit.SECONDS)).cause()
                    .isInstanceOfSatisfying(BusinessRuleViolationException.class, e -> assertThat(e.getErrorCode()).isEqualTo("LATE_FEE_WAIVER_NOT_PENDING"));
            second.rollback();
            assertThat(count("FROM app.ledger_entry WHERE tenant_id=? AND entry_type='LATE_FEE_WAIVER'", tenant)).isEqualTo(2);
            assertThat(netDue(due)).isEqualByComparingTo("1000");
        } finally {
            pool.shutdownNow();
            removeTenant();
        }
    }

    private Connection approver() throws Exception {
        Connection own = DriverManager.getConnection(System.getenv("EDU360_T10_JDBC_URL"),
                System.getenv("EDU360_T10_JDBC_USER"), System.getenv("EDU360_T10_JDBC_PASSWORD"));
        own.setAutoCommit(false);
        JdbcTemplate session = new JdbcTemplate(new SingleConnectionDataSource(own, true));
        session.queryForList("SELECT set_config('app.tenant_id',?,true),set_config('app.institution_scope','LIST',true),set_config('app.institution_ids',?,true)",
                tenant.toString(), school.toString());
        session.execute("SET LOCAL ROLE edu_app");
        return own;
    }

    private LateFeeWaiverApprovalOutcomeHandler handlerOn(Connection own) {
        SingleConnectionDataSource source = new SingleConnectionDataSource(own, true);
        return new LateFeeWaiverApprovalOutcomeHandler(new NamedParameterJdbcTemplate(source), mock(AuditLogService.class), new TenantClock(source));
    }

    /** Only this test's own tenant, in the test database. */
    private void removeTenant() {
        jdbc.execute("SET LOCAL session_replication_role = replica");
        for (String table : jdbc.queryForList("""
                SELECT c.table_name FROM information_schema.columns c JOIN information_schema.tables t USING (table_schema, table_name)
                 WHERE c.table_schema='app' AND c.column_name='tenant_id' AND t.table_type='BASE TABLE'
                """, String.class)) {
            jdbc.update("DELETE FROM app." + table + " WHERE tenant_id=?", tenant);
        }
        em.getTransaction().commit();
        em.getTransaction().begin();
    }

    // ---------------------------------------------------------------- calls

    private int night(LocalDate date) { return nightly.calculateForTenant(date, office); }

    private Map<String, Object> ask(Actor who, UUID due) {
        return as(who, () -> waivers.request(tenant, who.principal(), new WaiverInput(due, " Hospital ")));
    }

    private void refusedAsApplication(String code, Actor who, UUID due) {
        asApplication();
        refused(code, () -> ask(who, due));
        asOwner();
    }

    private Object decide(Actor who, UUID request, String decision) {
        return as(who, () -> inbox.decideApproval(tenant, request, new DecideApprovalRequestDto(null, decision, "Not now", null), who.principal()));
    }

    /** The school ladder may have one step or two; each person decides their own. */
    private void approveAll(UUID request, Actor... approvers) {
        int steps = count("FROM app.approval_step WHERE approval_request_id=?", request);
        assertThat(steps).isBetween(1, approvers.length);
        for (int i = 0; i < steps; i++) decide(approvers[i], request, "APPROVED");
    }

    private ApprovalRequest stored(UUID request) {
        return em.find(ApprovalRequest.class, new ApprovalRequestId(tenant, request));
    }

    private <T> T as(Actor who, Supplier<T> call) { return as(who, school, call); }

    /** One call as this person: what the service saved is written out and the session starts fresh, as in a real request. */
    private <T> T as(Actor who, UUID institution, Supplier<T> call) {
        em.clear();
        TenantContext.set(tenant, IsolationMode.SHARED, null, "LIST", Set.of(institution), who.role(), who.scope(), who.assignment(), false);
        jdbc.queryForList("SELECT set_config('app.institution_ids',?,true)", institution.toString());
        T answer = call.get();
        em.flush();
        em.clear();
        // The whole test is one transaction, so now() stands still; without this a later decision looks older than its request.
        asOwner();
        for (String table : List.of("approval_request", "approval_step")) {
            jdbc.update("UPDATE app." + table + " SET created_at=created_at-interval '1 hour' WHERE tenant_id=? AND created_at>now()"
                    + (table.equals("approval_step") ? " AND decision='PENDING'" : ""), tenant); // a decided step cannot be changed
        }
        asApplication();
        return answer;
    }

    private void savepoint(Runnable check) {
        jdbc.execute("SAVEPOINT before_refusal");
        check.run();
        em.clear();
        jdbc.execute("ROLLBACK TO SAVEPOINT before_refusal");
    }

    private void refused(String code, Supplier<?> call) {
        savepoint(() -> assertThatThrownBy(call::get)
                .isInstanceOfSatisfying(BusinessRuleViolationException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code)));
    }

    private void denied(Supplier<?> call) {
        savepoint(() -> assertThatThrownBy(call::get).isInstanceOfAny(UnauthorizedException.class, SelfApprovalForbiddenException.class));
    }

    private void asApplication() {
        jdbc.execute("SET LOCAL ROLE edu_app");
        assertThat(jdbc.queryForObject("SELECT current_user::text", String.class)).isEqualTo("edu_app");
    }

    private void asOwner() { jdbc.execute("RESET ROLE"); }

    private BigDecimal fine(UUID due) {
        return jdbc.queryForObject("SELECT COALESCE(sum(amount),0) FROM app.ledger_entry WHERE entry_type='LATE_FEE' AND student_installment_id=?", BigDecimal.class, due);
    }

    private BigDecimal netDue(UUID due) {
        return jdbc.queryForObject("SELECT net_due FROM app.v_installment_net_due WHERE student_installment_id=?", BigDecimal.class, due);
    }

    private List<String> waiverStatus() {
        return jdbc.queryForList("SELECT status FROM app.late_fee_waiver_request WHERE tenant_id=?", String.class, tenant);
    }

    private int count(String sql, Object... args) { return jdbc.queryForObject("SELECT count(*) " + sql, Integer.class, args); }

    // ---------------------------------------------------------------- data

    private Actor accountant() { return person("SCHOOL_ACCOUNTANT", ScopeType.INSTITUTION, school); }

    private Actor principal() { return person("SCHOOL_PRINCIPAL", ScopeType.INSTITUTION, school); }

    /** A user with one role, holding exactly the actions the reference data gives that role. */
    private Actor person(String role, ScopeType scope, UUID institution) {
        UUID user = insert("user_account", "user_account_id", "user_type,display_name,email,status", "STAFF", role, UUID.randomUUID() + "@example.test", "ACTIVE");
        UUID held = insert("user_role_assignment", "user_role_assignment_id", "user_account_id,role_definition_id,scope_type,institution_id,effective_from",
                user, role(role), scope.name(), institution, Timestamp.from(Instant.now().minusSeconds(86400)));
        return new Actor(user, new TenantPrincipal(tenant, user, UserType.STAFF, role, false), role, held, scope);
    }

    private UUID role(String code) {
        List<UUID> known = jdbc.queryForList("SELECT role_definition_id FROM app.role_definition WHERE tenant_id=? AND role_code=?", UUID.class, tenant, code);
        if (!known.isEmpty()) return known.get(0);
        UUID id = UUID.randomUUID();
        assertThat(jdbc.update("""
                INSERT INTO app.role_definition(tenant_id,role_definition_id,role_code,role_name,role_origin,role_level,base_standard_role,status,created_by,updated_by)
                SELECT ?,?,role_code,role_name,'STANDARD',role_level,role_code,'ACTIVE',?,? FROM ref.standard_role WHERE role_code=?
                """, tenant, id, office, office, code)).as("role " + code).isEqualTo(1);
        jdbc.update("INSERT INTO app.role_action(tenant_id,role_action_id,role_definition_id,action_code,created_by,updated_by) SELECT ?::uuid,gen_random_uuid(),?::uuid,action_code,?::uuid,?::uuid FROM (SELECT DISTINCT action_code FROM ref.standard_role_action WHERE role_code=?) granted",
                tenant, id, office, office, code);
        return id;
    }

    private UUID rule(LocalDate start, int freeDays, String mode, String amount, String cap) {
        return insert("late_fee_rule", "late_fee_rule_id", "institution_id,grace_days,calculation_mode,amount_or_percent,cap_amount,effective_from",
                school, freeDays, mode, new BigDecimal(amount), cap == null ? null : new BigDecimal(cap), start);
    }

    private void stop(UUID rule, LocalDate day) {
        jdbc.update("UPDATE app.late_fee_rule SET status='RETIRED',retired_on=? WHERE late_fee_rule_id=?", day, rule);
    }

    private UUID due(LocalDate date, String amount) {
        return insert("student_installment", "student_installment_id", "institution_id,student_fee_account_id,fee_assignment_id,installment_no,due_date,billed_amount",
                school, account, assignment, ++number, date, new BigDecimal(amount));
    }

    /** The discount's own record is not the subject here, so its foreign key is not checked. */
    private void discount(UUID due, String type, String amount) {
        jdbc.execute("SET LOCAL session_replication_role = replica");
        ledger(due, type, amount, "Discount", "fee_head_id," + (type.equals("CONCESSION") ? "concession_id" : "scholarship_award_id"), feeHead, UUID.randomUUID());
        jdbc.execute("SET LOCAL session_replication_role = origin");
    }

    private void ledger(UUID due, String type, String amount, String words, String columns, Object... values) {
        List<Object> all = new ArrayList<>(List.of(school, account, session, 2026, JAN_1, type, type.equals("CHARGE") ? "DEBIT" : "CREDIT", new BigDecimal(amount), due, words));
        all.addAll(List.of(values));
        insert("ledger_entry", "ledger_entry_id", "institution_id,student_fee_account_id,academic_session_id,financial_year,posting_date,entry_type,direction,amount,student_installment_id,narrative," + columns, all.toArray());
    }

    private UUID openPayment(UUID due) {
        UUID payment = insert("payment", "payment_id", "institution_id,student_fee_account_id,method,quoted_amount,status,request_key,expires_at",
                school, account, "GATEWAY", new BigDecimal("1000"), "PENDING", "it-" + UUID.randomUUID(), Timestamp.from(Instant.now().plusSeconds(900)));
        insert("payment_intent_item", "payment_intent_item_id", "institution_id,payment_id,student_installment_id,quoted_net_due", school, payment, due, new BigDecimal("1000"));
        return payment;
    }

    private void lock(LocalDate month) {
        jdbc.update("INSERT INTO app.financial_period_lock(tenant_id,period_lock_id,institution_id,period_month,lock_state,locked_by,locked_at,created_by,updated_by) VALUES (?,?,?,?,'LOCKED',?,now(),?,?)",
                tenant, UUID.randomUUID(), school, month, office, office, office);
    }

    private void seed(String tenantType) {
        jdbc.queryForList("SELECT set_config('app.tenant_id',?,true),set_config('app.institution_scope','LIST',true),set_config('app.institution_ids',?,true)",
                tenant.toString(), school.toString());
        jdbc.update("INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES (?,?)", tenant, tenantType);
        jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,'STAFF','Office',?,'ACTIVE',?,?)",
                tenant, office, office + "@example.test", office, office);
        for (UUID id : List.of(school, other)) {
            jdbc.update("INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,status,created_by,updated_by) VALUES (?,?,'SCHOOL',?,?,'DRAFT',?,?)",
                    tenant, id, id.equals(school) ? "SCH01" : "SCH02", id.equals(school) ? "School" : "Other school", office, office);
        }
        session = insert("academic_session", "academic_session_id", "institution_id,session_label,start_date,end_date,academic_year,status",
                school, "Year", today.minusMonths(6), today.plusMonths(5), today.getYear(), "ACTIVE");
        UUID schoolClass = insert("school_class", "class_id", "institution_id,display_order,class_name", school, 8, "Class 8");
        UUID section = insert("section", "section_id", "institution_id,academic_session_id,class_id,section_name", school, session, schoolClass, "A");
        UUID policy = insert("fee_policy", "fee_policy_id", "owner_kind,institution_id,version_no,policy_name,status,published_by,published_at,effective_from",
                "PRINCIPAL", school, 1, "Policy", "PUBLISHED", office, Timestamp.from(Instant.now()), today.minusMonths(6));
        feeHead = insert("fee_head", "fee_head_id", "fee_head_code,fee_head_name,category", "TUITION", "Tuition", "ACADEMIC");
        UUID structure = insert("fee_structure", "fee_structure_id", "institution_id,academic_session_id,class_id,fee_policy_id", school, session, schoolClass, policy);
        UUID student = insert("student_profile", "student_profile_id", "institution_id,student_code,full_name", school, "S-1", "Student");
        UUID enrollment = insert("student_enrollment", "enrollment_id", "student_profile_id,institution_id,academic_session_id,section_id,started_on",
                student, school, session, section, today.minusMonths(5));
        account = insert("student_fee_account", "student_fee_account_id", "student_profile_id", student);
        assignment = insert("fee_assignment", "fee_assignment_id", "institution_id,student_fee_account_id,enrollment_id,fee_structure_id,effective_from",
                school, account, enrollment, structure, today.minusMonths(5));
    }

    private UUID insert(String table, String key, String columns, Object... values) {
        UUID id = UUID.randomUUID();
        Object[] all = new Object[values.length + 4];
        all[0] = tenant;
        all[1] = id;
        System.arraycopy(values, 0, all, 2, values.length);
        all[all.length - 2] = office;
        all[all.length - 1] = office;
        jdbc.update("INSERT INTO app." + table + "(tenant_id," + key + "," + columns + ",created_by,updated_by) VALUES (?"
                + ",?".repeat(all.length - 1) + ")", all);
        return id;
    }
}
