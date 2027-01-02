package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.approval.StandaloneCollegeApprovals;
import com.edu360.api.approval.StandaloneSchoolApprovals;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.idempotency.IdempotencyService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Scholarships on a real Postgres (UD-60 to UD-62): from the scheme to the credits on the fee account.
 *
 * The test data is written by the login user, then every service call runs as edu_app with row security on. Most tests
 * are one transaction that is rolled back. The tests with two people at once must commit; they remove their tenant.
 * Run: set EDU360_T10_JDBC_URL, _USER and _PASSWORD (a superuser of a database with all migrations up to 178), then
 * mvnw -Dtest=ScholarshipIT test
 */
@EnabledIfEnvironmentVariable(named = "EDU360_T10_JDBC_URL", matches = ".+")
class ScholarshipIT {
    private final UUID tenant = UUID.randomUUID(), school = UUID.randomUUID(), staff = UUID.randomUUID(), approver = UUID.randomUUID();
    private final UUID session = UUID.randomUUID(), schoolClass = UUID.randomUUID(), section = UUID.randomUUID(), sectionB = UUID.randomUUID();
    private final UUID policy = UUID.randomUUID(), structure = UUID.randomUUID();
    private final TenantPrincipal user = new TenantPrincipal(tenant, staff, UserType.STAFF, "Accountant", false);
    private final LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
    private final List<Db> open = new ArrayList<>();
    private Db db;
    private JdbcTemplate jdbc;
    private UUID tuition;
    private boolean committed;
    private int number;

    private record Student(UUID profile, UUID enrollment) {}

    /** The services on one connection, which is one transaction. */
    private final class Db {
        final Connection connection;
        final JdbcTemplate jdbc;
        final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        final AuditLogService audit = mock(AuditLogService.class);
        final StandaloneSchoolApprovals ladder = mock(StandaloneSchoolApprovals.class);
        final ScholarshipService service;
        final ScholarshipListApprovalOutcomeHandler handler;
        final FeeAssignmentService fees;
        final OfflinePaymentService payments;
        final InstallmentSettlementPort settlement = mock(InstallmentSettlementPort.class);
        final ConcessionApprovalOutcomeHandler discounts;

        Db() throws SQLException {
            connection = DriverManager.getConnection(System.getenv("EDU360_T10_JDBC_URL"),
                    System.getenv("EDU360_T10_JDBC_USER"), System.getenv("EDU360_T10_JDBC_PASSWORD"));
            connection.setAutoCommit(false);
            jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
            when(permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.allow());
            StandaloneCollegeApprovals college = mock(StandaloneCollegeApprovals.class);
            when(ladder.stepRoles(any(), any(), any(), any())).thenReturn(null);
            when(college.stepRoles(any(), any(), any(), any())).thenReturn(null);
            ApprovalRequestRepository requests = mock(ApprovalRequestRepository.class);
            when(requests.saveAndFlush(any())).thenAnswer(call -> {
                ApprovalRequest r = call.getArgument(0);
                jdbc.update("INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,requested_by_user_id,requester_active_role,status,current_step_no,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                        tenant, r.getId().getApprovalRequestId(), r.getInstitutionId(), r.getProcessCode(), r.getSubjectType(), r.getSubjectId(),
                        r.getRequestedByUserId(), r.getRequesterActiveRole(), r.getStatus(), r.getCurrentStepNo(), staff, staff);
                return r;
            });
            ApprovalStepRepository steps = mock(ApprovalStepRepository.class);
            when(steps.saveAndFlush(any())).thenAnswer(call -> {
                ApprovalStep s = call.getArgument(0);
                jdbc.update("INSERT INTO app.approval_step(tenant_id,approval_step_id,approval_request_id,step_no,approver_role_code,decision,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)",
                        tenant, s.getId().getApprovalStepId(), s.getApprovalRequestId(), s.getStepNo(), s.getApproverRoleCode(), s.getDecision(), staff, staff);
                return s;
            });
            ScholarshipFees split = new ScholarshipFees(named);
            service = new ScholarshipService(named, permissions, split,
                    new ScholarshipApprovalRequests(named, requests, steps, ladder, college), mock(IdempotencyService.class), audit);
            FeeCredits credits = new FeeCredits(named, settlement);
            handler = new ScholarshipListApprovalOutcomeHandler(named, audit, split, credits);
            discounts = new ConcessionApprovalOutcomeHandler(named, audit, credits);
            fees = new FeeAssignmentService(named, permissions, audit);
            payments = new OfflinePaymentService(named, permissions, audit, settlement);
            open.add(this);
        }

        void scope() {
            jdbc.queryForList("SELECT set_config('app.tenant_id',?,true),set_config('app.institution_scope','LIST',true),set_config('app.institution_ids',?,true)",
                    tenant.toString(), school.toString());
        }

        void asApplication() {
            scope();
            jdbc.execute("SET LOCAL ROLE edu_app");
        }

        void decide(UUID listId, boolean approved) {
            UUID requestId = jdbc.queryForObject("SELECT approval_request_id FROM app.scholarship_award_list WHERE list_id=?", UUID.class, listId);
            handler.apply(tenant, ApprovalRequest.builder().id(new ApprovalRequestId(tenant, requestId)).processCode("SCHOLARSHIP_LIST")
                    .subjectType("SCHOLARSHIP_AWARD_LIST").subjectId(listId).build(), approved, approver);
            // What ApprovalInboxService does in the same transaction.
            jdbc.update("UPDATE app.approval_request SET status=?, final_decided_at=now() WHERE approval_request_id=?",
                    approved ? "APPROVED" : "REJECTED", requestId);
        }
    }

    /** A discount on the tuition of one instalment, waiting for approval. Call it after {@link #start}. */
    private UUID discount(Student student, int no, String amount) {
        UUID concession = UUID.randomUUID(), request = UUID.randomUUID();
        asOwner(() -> {
            Map<String, Object> row = installment(student, no);
            jdbc.update("INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,requested_by_user_id,requester_active_role,created_by,updated_by) VALUES (?,?,?,'CONCESSION','CONCESSION',?,?,'SCHOOL_ACCOUNTANT',?,?)",
                    tenant, request, school, concession, staff, staff, staff);
            jdbc.update("INSERT INTO app.concession(tenant_id,concession_id,institution_id,student_fee_account_id,student_installment_id,fee_head_id,amount,reason,requested_by,approval_request_id,status,created_by,updated_by) VALUES (?,?,?,?,?,?,?,'Help',?,?,'REQUESTED',?,?)",
                    tenant, concession, school, row.get("a"), row.get("i"), tuition, new BigDecimal(amount), staff, request, staff, staff);
        });
        return concession;
    }

    private Map<String, Object> installment(Student student, int no) {
        return jdbc.queryForMap("SELECT si.student_fee_account_id a, si.student_installment_id i FROM app.student_installment si JOIN app.student_fee_account a USING (tenant_id,student_fee_account_id) WHERE a.student_profile_id=? AND si.installment_no=?",
                student.profile(), no);
    }

    private void decideDiscount(Db on, UUID concession, boolean approved) {
        on.discounts.apply(tenant, ApprovalRequest.builder().id(new ApprovalRequestId(tenant, UUID.randomUUID())).processCode("CONCESSION")
                .subjectType("CONCESSION").subjectId(concession).build(), approved, approver);
    }

    private String discountStatus(UUID concession) {
        return jdbc.queryForObject("SELECT status FROM app.concession WHERE concession_id=?", String.class, concession);
    }

    private void openOnlinePayment(Student student, int no) {
        asOwner(() -> {
            Map<String, Object> row = installment(student, no);
            UUID payment = UUID.randomUUID();
            jdbc.update("INSERT INTO app.payment(tenant_id,payment_id,institution_id,student_fee_account_id,method,quoted_amount,status,request_key,expires_at,created_by,updated_by) VALUES (?,?,?,?,'GATEWAY',300,'PENDING',?,now()+interval '10 minutes',?,?)",
                    tenant, payment, school, row.get("a"), payment.toString(), staff, staff);
            jdbc.update("INSERT INTO app.payment_intent_item(tenant_id,payment_intent_item_id,institution_id,payment_id,student_installment_id,quoted_net_due,created_by,updated_by) VALUES (?,?,?,?,?,300,?,?)",
                    tenant, UUID.randomUUID(), school, payment, row.get("i"), staff, staff);
        });
    }

    private void lockThisMonth() {
        asOwner(() -> jdbc.update("INSERT INTO app.financial_period_lock(tenant_id,period_lock_id,institution_id,period_month,lock_state,locked_by,locked_at,created_by,updated_by) VALUES (?,?,?,?,'LOCKED',?,now(),?,?)",
                tenant, UUID.randomUUID(), school, today.withDayOfMonth(1), staff, staff, staff));
    }

    @BeforeEach
    void setUp() throws Exception {
        TenantContext.set(tenant, IsolationMode.SHARED, null, "LIST", Set.of(school), "SCHOOL_ACCOUNTANT", ScopeType.INSTITUTION);
        db = new Db();
        jdbc = db.jdbc;
        db.scope();
        jdbc.update("INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES (?,'STANDALONE_SCHOOL')", tenant);
        for (UUID account : List.of(staff, approver)) {
            jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,'STAFF','Staff',?,'ACTIVE',?,?)",
                    tenant, account, account + "@example.test", staff, staff);
        }
        school(school, "SCH01");
        jdbc.update("INSERT INTO app.academic_session(tenant_id,academic_session_id,institution_id,session_label,start_date,end_date,academic_year,status,created_by,updated_by) VALUES (?,?,?,'Year',?,?,?,'ACTIVE',?,?)",
                tenant, session, school, today.minusMonths(6), today.plusMonths(5), today.getYear(), staff, staff);
        jdbc.update("INSERT INTO app.school_class(tenant_id,class_id,institution_id,display_order,class_name,created_by,updated_by) VALUES (?,?,?,8,'Class 8',?,?)",
                tenant, schoolClass, school, staff, staff);
        for (UUID id : List.of(section, sectionB)) {
            jdbc.update("INSERT INTO app.section(tenant_id,section_id,institution_id,academic_session_id,class_id,section_name,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)",
                    tenant, id, school, session, schoolClass, id.equals(section) ? "A" : "B", staff, staff);
        }
        jdbc.update("INSERT INTO app.fee_policy(tenant_id,fee_policy_id,owner_kind,institution_id,version_no,policy_name,status,published_by,published_at,effective_from,created_by,updated_by) VALUES (?,?,'PRINCIPAL',?,1,'Policy','PUBLISHED',?,now(),?,?,?)",
                tenant, policy, school, staff, today.minusMonths(6), staff, staff);
        tuition = head("Tuition");
        UUID lab = head("Lab");
        // 600 tuition and 300 lab, in three instalments of 300.
        jdbc.update("INSERT INTO app.fee_structure(tenant_id,fee_structure_id,institution_id,academic_session_id,class_id,fee_policy_id,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)",
                tenant, structure, school, session, schoolClass, policy, staff, staff);
        for (UUID item : List.of(tuition, lab)) {
            jdbc.update("INSERT INTO app.fee_structure_line(tenant_id,fee_structure_line_id,institution_id,fee_structure_id,fee_head_id,amount,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)",
                    tenant, UUID.randomUUID(), school, structure, item, item.equals(tuition) ? 600 : 300, staff, staff);
        }
        for (int no = 1; no <= 3; no++) {
            jdbc.update("INSERT INTO app.fee_structure_installment(tenant_id,installment_template_id,institution_id,fee_structure_id,installment_no,due_date,amount,created_by,updated_by) VALUES (?,?,?,?,?,?,300,?,?)",
                    tenant, UUID.randomUUID(), school, structure, no, today.plusMonths(no), staff, staff);
        }
        UUID approval = UUID.randomUUID();
        jdbc.update("INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,requested_by_user_id,requester_active_role,created_by,updated_by) VALUES (?,?,?,'FEE_STRUCTURE','FEE_STRUCTURE',?,?,'SCHOOL_ACCOUNTANT',?,?)",
                tenant, approval, school, structure, staff, staff, staff);
        jdbc.update("UPDATE app.fee_structure SET status='PENDING_APPROVAL',approval_request_id=? WHERE fee_structure_id=?", approval, structure);
        jdbc.update("UPDATE app.fee_structure SET status='LIVE' WHERE fee_structure_id=?", structure);
    }

    @AfterEach
    void undoEverything() throws Exception {
        TenantContext.clear();
        for (Db each : open) {
            each.connection.rollback();
            each.connection.close();
        }
        if (!committed) return;
        try (Connection cleaner = DriverManager.getConnection(System.getenv("EDU360_T10_JDBC_URL"),
                System.getenv("EDU360_T10_JDBC_USER"), System.getenv("EDU360_T10_JDBC_PASSWORD"))) {
            JdbcTemplate clean = new JdbcTemplate(new SingleConnectionDataSource(cleaner, true));
            clean.execute("SET session_replication_role=replica");
            for (String table : clean.queryForList("SELECT c.table_name FROM information_schema.columns c JOIN information_schema.tables t USING (table_schema,table_name) WHERE c.table_schema='app' AND c.column_name='tenant_id' AND t.table_type='BASE TABLE'", String.class)) {
                clean.update("DELETE FROM app.\"" + table + "\" WHERE tenant_id=?", tenant);
            }
        }
    }

    private void school(UUID id, String code) {
        jdbc.update("INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,status,created_by,updated_by) VALUES (?,?,'SCHOOL',?,?,'DRAFT',?,?)",
                tenant, id, code, "School " + code, staff, staff);
    }

    private UUID head(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.fee_head(tenant_id,fee_head_id,fee_head_code,fee_head_name,category,created_by,updated_by) VALUES (?,?,?,?,'ACADEMIC',?,?)",
                tenant, id, name.toUpperCase(), name, staff, staff);
        jdbc.update("INSERT INTO app.fee_head_rule(tenant_id,fee_head_rule_id,fee_policy_id,fee_head_id,min_amount,max_amount,created_by,updated_by) VALUES (?,?,?,?,0,99999,?,?)",
                tenant, UUID.randomUUID(), policy, id, staff, staff);
        return id;
    }

    private Student student() {
        Student student = new Student(UUID.randomUUID(), UUID.randomUUID());
        jdbc.update("INSERT INTO app.student_profile(tenant_id,student_profile_id,institution_id,student_code,full_name,created_by,updated_by) VALUES (?,?,?,?,?,?,?)",
                tenant, student.profile(), school, "S-" + ++number, "Student " + number, staff, staff);
        jdbc.update("INSERT INTO app.student_enrollment(tenant_id,enrollment_id,student_profile_id,institution_id,academic_session_id,section_id,started_on,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?)",
                tenant, student.enrollment(), student.profile(), school, session, section, today.minusMonths(5), staff, staff);
        return student;
    }

    /** Students with their fees; after this the work is done with the rights of the application. */
    private void start(Student... withFees) {
        db.asApplication();
        assertThat(jdbc.queryForObject("SELECT current_user::text", String.class)).isEqualTo("edu_app");
        if (withFees.length > 0) {
            db.fees.assign(tenant, user, structure, new FeeAssignmentService.FeeAssignmentRequest(
                    Arrays.stream(withFees).map(Student::enrollment).toList()));
        }
    }

    private void asOwner(Runnable work) {
        jdbc.execute("RESET ROLE");
        work.run();
        jdbc.execute("SET LOCAL ROLE edu_app");
    }

    private ScholarshipService.SchemeRequest scheme(String name, String type, String value, UUID item) {
        return new ScholarshipService.SchemeRequest(school, session, policy, name, type, new BigDecimal(value), item, "ACTIVE");
    }

    private UUID newScheme(String type, String value, UUID item) {
        return (UUID) db.service.createScheme(tenant, user, scheme("Scheme " + UUID.randomUUID(), type, value, item), null).get("scholarshipSchemeId");
    }

    private static ScholarshipService.PickRequest picks(Student... students) {
        return new ScholarshipService.PickRequest(Arrays.stream(students)
                .map(s -> new ScholarshipService.Pick(s.enrollment(), "Good marks")).toList());
    }

    private UUID newList(UUID scheme, Student... students) {
        return (UUID) db.service.pickStudents(tenant, user, scheme, picks(students), null).get("listId");
    }

    private UUID sentList(UUID scheme, Student... students) {
        UUID list = newList(scheme, students);
        db.service.submit(tenant, user, list);
        return list;
    }

    /** Amount due and status per instalment. The view leaves payments out, so a paid instalment keeps its amount. */
    private String due(Student student) {
        return String.join(" ", jdbc.queryForList("""
            SELECT d.net_due::text || ':' || si.status FROM app.v_installment_net_due d
              JOIN app.student_installment si USING (tenant_id,student_installment_id)
              JOIN app.student_fee_account a ON a.student_fee_account_id=si.student_fee_account_id
             WHERE a.student_profile_id=? ORDER BY si.installment_no
            """, String.class, student.profile()));
    }

    private void pay(Db on, Student student, int no, String amount) {
        Map<String, Object> row = on.jdbc.queryForMap("SELECT si.student_fee_account_id, si.student_installment_id FROM app.student_installment si JOIN app.student_fee_account a USING (tenant_id,student_fee_account_id) WHERE a.student_profile_id=? AND si.installment_no=?",
                student.profile(), no);
        on.payments.record(tenant, user, new OfflinePaymentService.OfflinePaymentRequest((UUID) row.get("student_fee_account_id"),
                List.of((UUID) row.get("student_installment_id")), "CASH", new BigDecimal(amount), "it-" + UUID.randomUUID(), null, null, null));
    }

    private Map<String, Object> award(UUID list, Student student) {
        return jdbc.queryForMap("SELECT computed_amount::text c, applied_amount::text a, unused_reason r FROM app.scholarship_award WHERE list_id=? AND enrollment_id=?", list, student.enrollment());
    }

    private int count(String sql, Object... args) { return jdbc.queryForObject("SELECT count(*) " + sql, Integer.class, args); }

    private static org.assertj.core.api.AbstractThrowableAssert<?, ? extends Throwable> refused(String code, org.assertj.core.api.ThrowableAssert.ThrowingCallable work) {
        return assertThatThrownBy(work).isInstanceOf(BusinessRuleViolationException.class).hasFieldOrPropertyWithValue("errorCode", code);
    }

    @Test
    void aHundredIsSplitOverThreeInstalmentsToThePaisa() {
        Student student = student();
        start(student);
        UUID list = sentList(newScheme("FIXED", "100", null), student);
        assertThat(due(student)).as("nothing changes before the approval").isEqualTo("300.00:UNPAID 300.00:UNPAID 300.00:UNPAID");
        db.decide(list, true);
        assertThat(due(student)).isEqualTo("266.66:UNPAID 266.67:UNPAID 266.67:UNPAID");
        assertThat(award(list, student)).containsEntry("a", "100.00").containsEntry("r", null);
        assertThat(jdbc.queryForObject("SELECT sum(amount)::text FROM app.ledger_entry WHERE entry_type='SCHOLARSHIP' AND scholarship_award_id IS NOT NULL AND fee_head_id IS NOT NULL", String.class)).isEqualTo("100.00");
        assertThat(jdbc.queryForObject("SELECT b.signed_balance::text FROM app.v_student_fee_balance b", String.class)).isEqualTo("800.00");
        // The counter takes the lower amount.
        pay(db, student, 1, "266.66");
        assertThat(due(student)).startsWith("266.66:PAID");
        // The audit has the school of the list, and no student names or reasons.
        ArgumentCaptor<AuditEntry> entry = ArgumentCaptor.forClass(AuditEntry.class);
        org.mockito.Mockito.verify(db.audit, org.mockito.Mockito.atLeastOnce()).record(entry.capture());
        assertThat(entry.getAllValues()).allMatch(e -> school.equals(e.institutionId()))
                .noneMatch(e -> String.valueOf(e.newValues()).contains("Good marks"));
    }

    @Test
    void aPercentageOfOneFeeItemOnlyReducesThatItem() {
        Student student = student();
        start(student);
        UUID list = sentList(newScheme("PERCENT", "50", tuition), student);
        db.decide(list, true);
        assertThat(award(list, student)).containsEntry("c", "300.00").containsEntry("a", "300.00");
        assertThat(due(student)).isEqualTo("200.00:UNPAID 200.00:UNPAID 200.00:UNPAID");
        assertThat(count("FROM app.ledger_entry WHERE entry_type='SCHOLARSHIP' AND fee_head_id<>?", tuition)).isZero();
    }

    @Test
    void aFullScholarshipSettlesTheInstalmentsAndTheRestIsShownAsUnused() {
        Student student = student();
        start(student);
        UUID list = sentList(newScheme("FIXED", "1000", null), student);
        db.decide(list, true);
        assertThat(due(student)).isEqualTo("0.00:PAID 0.00:PAID 0.00:PAID");
        assertThat(count("FROM app.student_installment WHERE settled_by='CREDIT' AND paid_at IS NOT NULL")).isEqualTo(3);
        assertThat(award(list, student)).containsEntry("a", "900.00").containsEntry("r", "DUES_TOO_SMALL");
        assertThat(db.service.getAwardList(tenant, user, list)).extracting("unusedAmount").asString().isEqualTo("100.00");
    }

    @Test
    void aPaymentWhileTheListWaitsMovesTheShareToTheOthers() {
        Student one = student(), all = student();
        start(one, all);
        UUID list = sentList(newScheme("FIXED", "100", null), one, all);
        pay(db, one, 1, "300");
        for (int no = 1; no <= 3; no++) pay(db, all, no, "300");
        db.decide(list, true);
        assertThat(due(one)).isEqualTo("300.00:PAID 250.00:UNPAID 250.00:UNPAID");
        assertThat(award(list, all)).containsEntry("a", "0.00").containsEntry("r", "ALL_PAID");
        assertThat(count("FROM app.ledger_entry WHERE entry_type='SCHOLARSHIP'")).isEqualTo(4);
    }

    @Test
    void anInstalmentWithAnOpenOnlinePaymentIsLeftAlone() {
        Student student = student();
        start(student);
        UUID list = sentList(newScheme("FIXED", "100", null), student);
        openOnlinePayment(student, 1);
        db.decide(list, true);
        assertThat(due(student)).isEqualTo("300.00:UNPAID 250.00:UNPAID 250.00:UNPAID");
    }

    @Test
    void anOnlinePaymentTheParentLeftStopsNothingAfterItExpires() {
        Student student = student();
        start(student);
        UUID discount = discount(student, 2, "50");
        openOnlinePayment(student, 2);
        refused("CONCESSION_ONLINE_PAYMENT_OPEN", () -> decideDiscount(db, discount, true));
        asOwner(() -> jdbc.update("UPDATE app.payment SET expires_at=now()-interval '1 minute' WHERE status='PENDING' AND tenant_id=?", tenant));
        decideDiscount(db, discount, true);
        UUID list = sentList(newScheme("FIXED", "90", null), student);
        db.decide(list, true);
        assertThat(due(student)).isEqualTo("270.00:UNPAID 220.00:UNPAID 270.00:UNPAID");
    }

    @Test
    void aStudentWhoLeftGetsNothingButAStudentWhoMovedClassDoes() {
        Student left = student(), moved = student();
        start(left, moved);
        UUID list = sentList(newScheme("FIXED", "90", null), left, moved);
        asOwner(() -> {
            jdbc.update("UPDATE app.student_enrollment SET outcome='WITHDRAWN', ended_on=current_date WHERE enrollment_id=?", left.enrollment());
            jdbc.update("UPDATE app.student_enrollment SET section_id=? WHERE enrollment_id=?", sectionB, moved.enrollment());
        });
        db.decide(list, true);
        assertThat(award(list, left)).containsEntry("a", "0.00").containsEntry("r", "STUDENT_LEFT");
        assertThat(due(left)).isEqualTo("300.00:UNPAID 300.00:UNPAID 300.00:UNPAID");
        assertThat(due(moved)).isEqualTo("270.00:UNPAID 270.00:UNPAID 270.00:UNPAID");
        // A list with a student who already left cannot even be sent.
        UUID other = newScheme("FIXED", "10", null);
        refused("SCHOLARSHIP_STUDENT_NOT_IN_SCHOOL", () -> newList(other, left));
    }

    @Test
    void twoSchemesAndADiscountNeverGoBelowZero() {
        Student student = student();
        start(student);
        UUID first = sentList(newScheme("PERCENT", "80", null), student), second = sentList(newScheme("PERCENT", "50", null), student);
        decideDiscount(db, discount(student, 1, "50"), true);
        db.decide(first, true);
        db.decide(second, true);
        assertThat(due(student)).isEqualTo("0.00:PAID 0.00:PAID 0.00:PAID");
        assertThat(award(first, student)).containsEntry("a", "720.00");
        assertThat(award(second, student)).containsEntry("c", "450.00").containsEntry("a", "130.00").containsEntry("r", "DUES_TOO_SMALL");
        assertThat(count("FROM (SELECT 1 FROM app.ledger_entry GROUP BY student_installment_id,fee_head_id HAVING sum(CASE direction WHEN 'DEBIT' THEN amount ELSE -amount END)<0) wrong")).isZero();
    }

    @Test
    void aLockedMonthKeepsTheListWaiting() {
        Student student = student();
        start(student);
        UUID list = sentList(newScheme("FIXED", "100", null), student);
        lockThisMonth();
        refused("SCHOLARSHIP_PERIOD_LOCKED", () -> db.decide(list, true)).hasMessageContaining("accounts are locked");
        assertThat(count("FROM app.scholarship_award_list WHERE status='PENDING_APPROVAL'")).isEqualTo(1);
        db.decide(list, false);
        assertThat(count("FROM app.scholarship_award_list WHERE status='REJECTED'")).as("a rejection posts nothing").isEqualTo(1);
    }

    @Test
    void aRejectedListIsCorrectedAndSentAgain() {
        Student first = student(), second = student();
        start(first, second);
        UUID list = sentList(newScheme("FIXED", "90", null), first);
        refused("INVALID_STATUS_CHANGE", () -> db.service.replaceStudents(tenant, user, list, picks(second)));
        refused("INVALID_STATUS_CHANGE", () -> db.service.submit(tenant, user, list));
        db.decide(list, false);
        db.service.replaceStudents(tenant, user, list, picks(second));
        db.service.submit(tenant, user, list);
        db.decide(list, true);
        refused("SCHOLARSHIP_LIST_NOT_PENDING", () -> db.decide(list, true));
        assertThat(due(first)).startsWith("300.00");
        assertThat(due(second)).startsWith("270.00");
        assertThat(count("FROM app.approval_request WHERE process_code='SCHOLARSHIP_LIST'")).isEqualTo(2);
        refused("INVALID_STATUS_CHANGE", () -> db.service.replaceStudents(tenant, user, list, picks(first)));
    }

    @Test
    void wrongPicksAreRefused() {
        Student student = student(), noFees = student();
        UUID otherSchool = UUID.randomUUID();
        start(student);
        UUID scheme = newScheme("FIXED", "90", null);
        refused("SCHOLARSHIP_LIST_EMPTY", () -> newList(scheme));
        refused("SCHOLARSHIP_STUDENT_TWICE", () -> newList(scheme, student, student));
        refused("SCHOLARSHIP_STUDENT_NOT_IN_SCHOOL", () -> newList(scheme, student, new Student(UUID.randomUUID(), UUID.randomUUID())));
        refused("SCHOLARSHIP_INVALID", () -> db.service.pickStudents(tenant, user, scheme,
                new ScholarshipService.PickRequest(List.of(new ScholarshipService.Pick(student.enrollment(), " a "))), null));
        UUID nothing = newList(scheme, noFees);
        refused("SCHOLARSHIP_NOTHING_TO_REDUCE", () -> db.service.submit(tenant, user, nothing));
        db.service.replaceStudents(tenant, user, nothing, picks());
        refused("SCHOLARSHIP_LIST_EMPTY", () -> db.service.submit(tenant, user, nothing));
        sentList(scheme, student);
        refused("SCHOLARSHIP_ALREADY_GIVEN", () -> newList(scheme, student)).hasMessageContaining("Student 1");

        // A student of another school of the same tenant.
        Student elsewhere = student();
        asOwner(() -> {
            school(otherSchool, "SCH02");
            jdbc.execute("SET LOCAL session_replication_role=replica");
            jdbc.update("UPDATE app.student_profile SET institution_id=? WHERE student_profile_id=?", otherSchool, elsewhere.profile());
            jdbc.update("UPDATE app.student_enrollment SET institution_id=? WHERE enrollment_id=?", otherSchool, elsewhere.enrollment());
            jdbc.execute("SET LOCAL session_replication_role=origin");
        });
        refused("SCHOLARSHIP_STUDENT_NOT_IN_SCHOOL", () -> newList(scheme, elsewhere));
    }

    @Test
    void anotherTenantSeesNothing() {
        Student student = student();
        start(student);
        UUID scheme = newScheme("FIXED", "90", null), list = newList(scheme, student);
        UUID stranger = UUID.randomUUID();
        jdbc.queryForList("SELECT set_config('app.tenant_id',?,true)", stranger.toString());
        assertThatThrownBy(() -> db.service.getScheme(tenant, user, scheme)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> db.service.getAwardList(stranger, user, list)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void aSchemeMovesForwardOnlyAndAClosedOneTakesNoStudents() {
        Student student = student();
        start(student);
        UUID scheme = newScheme("FIXED", "90", null), list = newList(scheme, student);
        ScholarshipService.SchemeRequest close = new ScholarshipService.SchemeRequest(null, null, null, null, null, null, null, "RETIRED");
        refused("IF_MATCH_REQUIRED", () -> db.service.updateScheme(tenant, user, scheme, null, close));
        refused("VERSION_CONFLICT", () -> db.service.updateScheme(tenant, user, scheme, "\"99\"", close));
        refused("INVALID_STATUS_CHANGE", () -> db.service.updateScheme(tenant, user, scheme, "\"1\"", scheme("New name", "FIXED", "1", null)));
        db.service.submit(tenant, user, list);
        refused("SCHOLARSHIP_LIST_WAITING", () -> db.service.updateScheme(tenant, user, scheme, "\"1\"", close));
        db.decide(list, false);
        assertThat(db.service.updateScheme(tenant, user, scheme, "\"1\"", close)).containsEntry("status", "RETIRED").containsEntry("version", 2);
        refused("SCHOLARSHIP_SCHEME_NOT_ACTIVE", () -> db.service.submit(tenant, user, list));
        refused("SCHOLARSHIP_SCHEME_NOT_ACTIVE", () -> newList(scheme, student));
        refused("INVALID_STATUS_CHANGE", () -> db.service.updateScheme(tenant, user, scheme, "\"2\"",
                new ScholarshipService.SchemeRequest(null, null, null, null, null, null, null, "ACTIVE")));
        refused("SCHOLARSHIP_INVALID", () -> db.service.createScheme(tenant, user, scheme("Too much", "PERCENT", "101", null), null));
    }

    @Test
    void aSecondSchemeWithTheSameNameIsRefused() {
        start();
        db.service.createScheme(tenant, user, scheme("Merit", "FIXED", "90", null), null);
        assertThatThrownBy(() -> db.service.createScheme(tenant, user, scheme(" Merit ", "FIXED", "90", null), null))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void theReadsShowWhatCanBeUsed() {
        Student student = student(), other = student();
        start(student, other);
        UUID scheme = newScheme("FIXED", "1000", null), list = newList(scheme, student);
        assertThat(db.service.options(tenant, user, school)).extracting("feeHeads").asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST).hasSize(2);
        assertThat(db.service.listSchemes(tenant, user, school)).singleElement().extracting(row -> row.get("feePolicyName")).isEqualTo("Policy");
        assertThat(db.service.listAwardLists(tenant, user, school)).singleElement().extracting(row -> row.get("students")).isEqualTo(1L);
        assertThat(db.service.candidates(tenant, user, scheme, null, null)).extracting("students").asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST).hasSize(2);
        assertThat(db.service.candidates(tenant, user, scheme, "s-2", section)).extracting("students").asString()
                .contains("Student 2", "Class 8-A").doesNotContain("Student 1");
        assertThat(db.service.candidates(tenant, user, scheme, "%", null)).extracting("students").asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST).isEmpty();
        assertThat(db.service.getAwardList(tenant, user, list).toString()).contains("usable=900.00", "unused=100.00", "unusedReason=DUES_TOO_SMALL", "Good marks");
        when(db.permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.deny("NO", "no"));
        assertThatThrownBy(() -> db.service.getAwardList(tenant, user, list)).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void withoutManagementTheManagementStepIsStillMade() {
        Student student = student();
        start(student);
        sentList(newScheme("FIXED", "90", null), student);
        assertThat(jdbc.queryForObject("SELECT approver_role_code FROM app.approval_step", String.class)).isEqualTo("MANAGEMENT");
        // A standalone school uses its own ladder (TPA-16).
        when(db.ladder.stepRoles(eq(tenant), eq(school), any(), eq("SCHOOL_ACCOUNTANT"))).thenReturn(List.of("SCHOOL_PRINCIPAL", "MANAGEMENT"));
        UUID list = newList(newScheme("FIXED", "10", null), student);
        assertThat(db.service.submit(tenant, user, list)).containsEntry("approvers", "the Principal, then Management");
    }

    @Test
    void theApproverReadsTheSchemeTheStudentsAndTheTotal() {
        Student first = student(), second = student();
        start(first, second);
        UUID list = sentList(newScheme("FIXED", "1500", null), first, second);
        com.edu360.api.approval.ApprovalInboxService inbox = new com.edu360.api.approval.ApprovalInboxService(
                mock(ApprovalRequestRepository.class), mock(ApprovalStepRepository.class), db.audit,
                mock(com.edu360.api.guardian.StudentGuardianLinkRepository.class), mock(com.edu360.api.institution.InstitutionRepository.class),
                mock(com.edu360.api.academic.PromotionRunRepository.class), db.permissions, mock(com.edu360.api.approval.ApprovalRouting.class),
                mock(com.edu360.api.institution.LeaveApproverSettingRepository.class), mock(com.edu360.api.approval.ApprovalScopeResolver.class));
        ReflectionTestUtils.setField(inbox, "jdbcTemplate", jdbc);
        ApprovalRequest request = ApprovalRequest.builder().id(new ApprovalRequestId(tenant, UUID.randomUUID()))
                .processCode("SCHOLARSHIP_LIST").subjectType("SCHOLARSHIP_AWARD_LIST").subjectId(list).build();
        assertThat((String) ReflectionTestUtils.invokeMethod(inbox, "subjectDisplay", request))
                .startsWith("Scholarship · Scheme ").endsWith(" · 2 students · ₹3,000.00");
    }

    // ---- discounts (concessions) use the same steps

    @Test
    void aDiscountOfTheWholeAmountSettlesTheInstalmentEverywhere() {
        Student student = student();
        start(student);
        UUID whole = discount(student, 1, "300");
        asOwner(() -> jdbc.update("UPDATE app.student_installment SET due_date=current_date-20 WHERE installment_no=1 AND tenant_id=?", tenant));
        String overdue = "FROM app.v_student_overdue_flag WHERE has_overdue AND student_profile_id=?";
        assertThat(count(overdue, student.profile())).isEqualTo(1);
        decideDiscount(db, whole, true);
        assertThat(due(student)).isEqualTo("0.00:PAID 300.00:UNPAID 300.00:UNPAID");
        assertThat(discountStatus(whole)).isEqualTo("APPLIED");
        assertThat(jdbc.queryForObject("SELECT settled_by FROM app.student_installment WHERE status='PAID'", String.class)).isEqualTo("CREDIT");
        UUID id = (UUID) installment(student, 1).get("i");
        org.mockito.Mockito.verify(db.settlement).installmentsPaid(tenant, List.of(id));
        // Hall tickets, report cards, the no-dues check and the dues report read these.
        assertThat(count(overdue, student.profile())).isZero();
        assertThat(jdbc.queryForObject("SELECT app.fn_fee_balance(?,?)", BigDecimal.class, tenant, student.profile())).isEqualByComparingTo("0");
        assertThat(count("FROM app.v_fee_invoice WHERE invoice_id=? AND status='PAID' AND outstanding_amount=0 AND paid_amount=0", id)).isEqualTo(1);
    }

    @Test
    void aPartDiscountLeavesTheRestToPay() {
        Student student = student();
        start(student);
        decideDiscount(db, discount(student, 1, "100.50"), true);
        assertThat(due(student)).isEqualTo("199.50:UNPAID 300.00:UNPAID 300.00:UNPAID");
        org.mockito.Mockito.verify(db.settlement, org.mockito.Mockito.never()).installmentsPaid(any(), any());
        pay(db, student, 1, "199.50");
        UUID rejected = discount(student, 2, "10");
        decideDiscount(db, rejected, false);
        assertThat(discountStatus(rejected)).isEqualTo("REJECTED");
        assertThat(due(student)).isEqualTo("199.50:PAID 300.00:UNPAID 300.00:UNPAID");
    }

    @Test
    void aDiscountWaitsWhileItCannotBeApplied() {
        Student student = student();
        start(student);
        UUID online = discount(student, 1, "50"), paid = discount(student, 2, "50"), tooMuch = discount(student, 3, "200"), locked = discount(student, 3, "150");
        openOnlinePayment(student, 1);
        refused("CONCESSION_ONLINE_PAYMENT_OPEN", () -> decideDiscount(db, online, true)).hasMessageContaining("online payment");
        pay(db, student, 2, "300");
        refused("CONCESSION_INSTALLMENT_NOT_OPEN", () -> decideDiscount(db, paid, true));
        db.decide(sentList(newScheme("FIXED", "150", null), student), true);
        refused("CONCESSION_EXCEEDS_OUTSTANDING", () -> decideDiscount(db, tooMuch, true));
        lockThisMonth();
        refused("CONCESSION_PERIOD_LOCKED", () -> decideDiscount(db, locked, true))
                .hasMessageContaining("accounts are locked").hasMessageContaining("The request keeps waiting");
        for (UUID each : List.of(online, paid, tooMuch, locked)) assertThat(discountStatus(each)).isEqualTo("REQUESTED");
        assertThat(count("FROM app.ledger_entry WHERE entry_type='CONCESSION'")).isZero();
        decideDiscount(db, locked, false);
        assertThat(discountStatus(locked)).as("a rejection is always possible").isEqualTo("REJECTED");
        // The provider says the payment failed: now the discount works, when the month is open.
        asOwner(() -> {
            jdbc.update("UPDATE app.payment SET status='FAILED', failure_reason='Cancelled' WHERE status='PENDING' AND tenant_id=?", tenant);
            jdbc.update("DELETE FROM app.financial_period_lock WHERE tenant_id=?", tenant);
        });
        decideDiscount(db, online, true);
        assertThat(due(student)).startsWith("250.00:UNPAID");
    }

    // ---- two people at the same time: committed data, two connections

    private void commit(Db which) throws SQLException {
        committed = true;
        which.connection.commit();
    }

    /** {@code first} does its work and waits; {@code second} must block on it, and goes on after the commit. */
    private Throwable race(Runnable first, Db second, Runnable secondWork) throws Exception {
        db.asApplication();
        first.run();
        int pid = second.jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
        CompletableFuture<Throwable> other = CompletableFuture.supplyAsync(() -> {
            TenantContext.set(tenant, IsolationMode.SHARED, null, "LIST", Set.of(school), "SCHOOL_ACCOUNTANT", ScopeType.INSTITUTION);
            try {
                second.asApplication();
                secondWork.run();
                return null;
            } catch (Throwable ex) {
                // A refused request is rolled back, as Spring does; else its locks would stay.
                try {
                    second.connection.rollback();
                } catch (SQLException rollback) {
                    ex.addSuppressed(rollback);
                }
                return ex;
            } finally {
                TenantContext.clear();
            }
        });
        Db watcher = new Db();
        boolean waiting = false;
        for (int i = 0; i < 200 && !waiting && !other.isDone(); i++) {
            waiting = watcher.jdbc.queryForObject("SELECT cardinality(pg_blocking_pids(?))>0", Boolean.class, pid);
            if (!waiting) Thread.sleep(25);
        }
        assertThat(waiting).as("the second person waits for the first").isTrue();
        db.connection.commit();
        return other.get(20, TimeUnit.SECONDS);
    }

    @Test
    void twoApprovalsAtTheSameTimePostOnce() throws Exception {
        Student student = student();
        start(student);
        UUID list = sentList(newScheme("FIXED", "90", null), student);
        commit(db);
        Db second = new Db();
        Throwable result = race(() -> db.decide(list, true), second, () -> second.decide(list, true));
        assertThat(result).hasFieldOrPropertyWithValue("errorCode", "SCHOLARSHIP_LIST_NOT_PENDING");
        db.scope();
        assertThat(jdbc.queryForObject("SELECT sum(amount)::text FROM app.ledger_entry WHERE tenant_id=? AND entry_type='SCHOLARSHIP'", String.class, tenant)).isEqualTo("90.00");
    }

    @Test
    void sendingTwiceAtTheSameTimeMakesOneRequest() throws Exception {
        Student student = student();
        start(student);
        UUID scheme = newScheme("FIXED", "90", null), list = newList(scheme, student), twin = newList(scheme, student);
        commit(db);
        Db second = new Db();
        assertThat(race(() -> db.service.submit(tenant, user, list), second, () -> second.service.submit(tenant, user, list)))
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_STATUS_CHANGE");
        db.scope();
        // The same student in another draft of the scheme cannot be sent any more.
        refused("SCHOLARSHIP_ALREADY_GIVEN", () -> db.service.submit(tenant, user, twin));
        assertThat(count("FROM app.approval_request WHERE tenant_id=? AND process_code='SCHOLARSHIP_LIST'", tenant)).isEqualTo(1);
    }

    @Test
    void aPaymentDuringTheApprovalSeesTheNewAmount() throws Exception {
        Student student = student();
        start(student);
        UUID list = sentList(newScheme("FIXED", "90", null), student);
        commit(db);
        Db second = new Db();
        assertThat(race(() -> db.decide(list, true), second, () -> pay(second, student, 1, "300")))
                .hasFieldOrPropertyWithValue("errorCode", "PARTIAL_PAYMENT_NOT_ALLOWED");
    }

    @Test
    void anApprovalDuringAPaymentSkipsThePaidInstalment() throws Exception {
        Student student = student();
        start(student);
        UUID list = sentList(newScheme("FIXED", "90", null), student);
        commit(db);
        Db second = new Db();
        assertThat(race(() -> pay(db, student, 1, "300"), second, () -> second.decide(list, true))).isNull();
        second.connection.commit();
        db.scope();
        assertThat(due(student)).isEqualTo("300.00:PAID 255.00:UNPAID 255.00:UNPAID");
    }

    @Test
    void twoApprovalsOfOneDiscountPostOnce() throws Exception {
        Student student = student();
        start(student);
        UUID discount = discount(student, 1, "300");
        commit(db);
        Db second = new Db();
        assertThat(race(() -> decideDiscount(db, discount, true), second, () -> decideDiscount(second, discount, true)))
                .hasFieldOrPropertyWithValue("errorCode", "CONCESSION_NOT_PENDING");
        db.scope();
        assertThat(due(student)).startsWith("0.00:PAID");
    }

    @Test
    void aDiscountAndAScholarshipAtTheSameMomentNeverGoBelowZero() throws Exception {
        Student student = student();
        start(student);
        UUID discount = discount(student, 1, "250"), list = sentList(newScheme("FIXED", "300", null), student);
        commit(db);
        // The discount is first: the scholarship sees 50 left on the first instalment and moves the rest.
        Db second = new Db();
        assertThat(race(() -> decideDiscount(db, discount, true), second, () -> second.decide(list, true))).isNull();
        second.connection.commit();
        db.scope();
        assertThat(due(student)).isEqualTo("0.00:PAID 175.00:UNPAID 175.00:UNPAID");
    }

    @Test
    void aScholarshipFirstLeavesTheDiscountWaitingWhenItNoLongerFits() throws Exception {
        Student student = student();
        start(student);
        UUID discount = discount(student, 1, "250"), list = sentList(newScheme("FIXED", "300", null), student);
        commit(db);
        Db second = new Db();
        assertThat(race(() -> db.decide(list, true), second, () -> decideDiscount(second, discount, true)))
                .hasFieldOrPropertyWithValue("errorCode", "CONCESSION_EXCEEDS_OUTSTANDING");
        db.scope();
        assertThat(discountStatus(discount)).isEqualTo("REQUESTED");
        assertThat(due(student)).isEqualTo("200.00:UNPAID 200.00:UNPAID 200.00:UNPAID");
    }

    @Test
    void aPaymentFirstRefusesTheDiscount() throws Exception {
        Student student = student();
        start(student);
        UUID discount = discount(student, 1, "50");
        commit(db);
        Db second = new Db();
        assertThat(race(() -> pay(db, student, 1, "300"), second, () -> decideDiscount(second, discount, true)))
                .hasFieldOrPropertyWithValue("errorCode", "CONCESSION_INSTALLMENT_NOT_OPEN");
    }
}
