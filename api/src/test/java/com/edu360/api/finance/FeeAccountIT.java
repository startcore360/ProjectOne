package com.edu360.api.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * Student account, discount requests and receipts on a real Postgres. The data is written by the login user; every
 * service call runs as edu_app with row security on. Everything is rolled back, except in the test of two requests at
 * the same moment, which removes its own tenant.
 * Run: set EDU360_T10_JDBC_URL, _USER and _PASSWORD (a superuser of a database with all migrations), then
 * mvnw -Dtest=FeeAccountIT test
 */
@EnabledIfEnvironmentVariable(named = "EDU360_T10_JDBC_URL", matches = ".+")
class FeeAccountIT {
    private final UUID tenant = UUID.randomUUID(), school = UUID.randomUUID(), otherSchool = UUID.randomUUID();
    private final UUID session = UUID.randomUUID(), schoolClass = UUID.randomUUID(), section = UUID.randomUUID();
    private final UUID policy = UUID.randomUUID(), structure = UUID.randomUUID();
    private final TenantPrincipal accountant = person(UserType.STAFF), principal = person(UserType.STAFF);
    private final TenantPrincipal clerk = person(UserType.STAFF), otherAccountant = person(UserType.STAFF);
    private final TenantPrincipal mother = person(UserType.GUARDIAN), father = person(UserType.GUARDIAN), stranger = person(UserType.GUARDIAN);
    private final LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
    private final Map<UUID, Set<String>> rights = new HashMap<>();
    private final Map<UUID, UUID> places = new HashMap<>();
    private final Map<String, UUID> heads = new HashMap<>();
    private final AuditLogService audit = mock(AuditLogService.class);
    private Connection connection;
    private JdbcTemplate jdbc;
    private Services on;
    private int number;

    private record Services(FeeAssignmentService fees, FeeReadService reads, FeeReceiptService receipts,
            ConcessionService concessions, ConcessionApprovalOutcomeHandler decisions, OfflinePaymentService payments) {}
    private record Student(UUID profile, UUID account) {}

    private TenantPrincipal person(UserType type) { return new TenantPrincipal(tenant, UUID.randomUUID(), type, "Person", false); }

    @BeforeEach
    void setUp() throws Exception {
        connection = open();
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        on = services(jdbc);
        grant(accountant, school, "LEDGER_VIEW", "RECEIPT_DOWNLOAD", "CONCESSION_REQUEST", "PAYMENT_OFFLINE_RECORD");
        grant(principal, school, "LEDGER_VIEW", "CONCESSION_APPROVE");
        grant(clerk, school, "RECEIPT_DOWNLOAD");
        grant(otherAccountant, otherSchool, "LEDGER_VIEW", "RECEIPT_DOWNLOAD", "CONCESSION_REQUEST");
        // The scope of a parent's role is the school, so RECEIPT_DOWNLOAD alone would match every student of it.
        for (TenantPrincipal parent : List.of(mother, father, stranger)) grant(parent, school, "FEE_VIEW_OWN", "RECEIPT_DOWNLOAD");
        seed();
    }

    private void seed() {
        see(school, otherSchool);
        UUID by = accountant.userAccountId();
        jdbc.update("INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES (?,'UNIVERSITY_GROUP')", tenant);
        for (TenantPrincipal someone : List.of(accountant, principal, clerk, otherAccountant, mother, father, stranger)) {
            jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,?,?,?,'ACTIVE',?,?)",
                    tenant, someone.userAccountId(), someone.userType().name(), someone == principal ? "Principal Rao" : "Person",
                    someone.userAccountId() + "@example.test", by, by);
        }
        for (UUID place : List.of(school, otherSchool)) {
            jdbc.update("INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,status,created_by,updated_by) VALUES (?,?,'SCHOOL',?,?,'DRAFT',?,?)",
                    tenant, place, place == school ? "SCH01" : "SCH02", place == school ? "First school" : "Second school", by, by);
        }
        jdbc.update("INSERT INTO app.academic_session(tenant_id,academic_session_id,institution_id,session_label,start_date,end_date,academic_year,status,created_by,updated_by) VALUES (?,?,?,'Year',?,?,?,'ACTIVE',?,?)",
                tenant, session, school, today.minusMonths(6), today.plusMonths(5), today.getYear(), by, by);
        jdbc.update("INSERT INTO app.school_class(tenant_id,class_id,institution_id,display_order,class_name,created_by,updated_by) VALUES (?,?,?,8,'Class 8',?,?)",
                tenant, schoolClass, school, by, by);
        jdbc.update("INSERT INTO app.section(tenant_id,section_id,institution_id,academic_session_id,class_id,section_name,created_by,updated_by) VALUES (?,?,?,?,?,'A',?,?)",
                tenant, section, school, session, schoolClass, by, by);
        jdbc.update("INSERT INTO app.fee_policy(tenant_id,fee_policy_id,owner_kind,institution_id,version_no,policy_name,status,published_by,published_at,effective_from,created_by,updated_by) VALUES (?,?,'PRINCIPAL',?,1,'Policy','PUBLISHED',?,now(),?,?,?)",
                tenant, policy, school, by, today.minusMonths(6), by, by);
        jdbc.update("INSERT INTO app.fee_structure(tenant_id,fee_structure_id,institution_id,academic_session_id,class_id,fee_policy_id,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)",
                tenant, structure, school, session, schoolClass, policy, by, by);
        for (String name : List.of("Tuition", "Lab", "Library")) {
            UUID id = UUID.randomUUID();
            heads.put(name, id);
            jdbc.update("INSERT INTO app.fee_head(tenant_id,fee_head_id,fee_head_code,fee_head_name,category,created_by,updated_by) VALUES (?,?,?,?,?,?,?)",
                    tenant, id, name.toUpperCase(), name, name.equals("Library") ? "LIBRARY" : "ACADEMIC", by, by);
            jdbc.update("INSERT INTO app.fee_head_rule(tenant_id,fee_head_rule_id,fee_policy_id,fee_head_id,min_amount,max_amount,created_by,updated_by) VALUES (?,?,?,?,0,99999,?,?)",
                    tenant, UUID.randomUUID(), policy, id, by, by);
            if (name.equals("Library")) continue; // The library item is not part of the students' fees.
            jdbc.update("INSERT INTO app.fee_structure_line(tenant_id,fee_structure_line_id,institution_id,fee_structure_id,fee_head_id,amount,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)",
                    tenant, UUID.randomUUID(), school, structure, id, name.equals("Tuition") ? 900 : 100, by, by);
        }
        for (int no = 1; no <= 2; no++) {
            jdbc.update("INSERT INTO app.fee_structure_installment(tenant_id,installment_template_id,institution_id,fee_structure_id,installment_no,due_date,amount,created_by,updated_by) VALUES (?,?,?,?,?,?,500,?,?)",
                    tenant, UUID.randomUUID(), school, structure, no, no == 1 ? today.minusDays(5) : today.plusMonths(3), by, by);
        }
        UUID approval = UUID.randomUUID();
        jdbc.update("INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,requested_by_user_id,requester_active_role,created_by,updated_by) VALUES (?,?,?,'FEE_STRUCTURE','FEE_STRUCTURE',?,?,'SCHOOL_ACCOUNTANT',?,?)",
                tenant, approval, school, structure, by, by, by);
        jdbc.update("UPDATE app.fee_structure SET status='PENDING_APPROVAL',approval_request_id=? WHERE fee_structure_id=?", approval, structure);
        jdbc.update("UPDATE app.fee_structure SET status='LIVE' WHERE fee_structure_id=?", structure);
    }

    @AfterEach
    void undoEverything() throws Exception {
        TenantContext.clear();
        connection.rollback();
        connection.close();
    }

    // ---------------------------------------------------------------- helpers

    private static Connection open() throws Exception {
        Connection opened = DriverManager.getConnection(System.getenv("EDU360_T10_JDBC_URL"),
                System.getenv("EDU360_T10_JDBC_USER"), System.getenv("EDU360_T10_JDBC_PASSWORD"));
        opened.setAutoCommit(false);
        return opened;
    }

    private void grant(TenantPrincipal who, UUID place, String... actions) {
        rights.put(who.userAccountId(), Set.of(actions));
        places.put(who.userAccountId(), place);
    }

    private Services services(JdbcTemplate db) {
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        when(permissions.can(any(), anyString(), any(), any())).thenAnswer(call -> allowed(call.getArgument(0), call.getArgument(1), call.getArgument(2))
                ? PermissionDecision.allow() : PermissionDecision.deny("ACTION_NOT_GRANTED", "no"));
        when(permissions.ownScope(any())).thenAnswer(call -> RbacScope.institution(places.get(((RbacPrincipal) call.getArgument(0)).userAccountId())));
        doAnswer(call -> {
            if (!allowed(call.getArgument(0), call.getArgument(1), call.getArgument(2))) throw new UnauthorizedException("no " + call.getArgument(1));
            return null;
        }).when(permissions).authorize(any(), anyString(), any(), any());
        // The two JPA repositories, as plain inserts on the same connection.
        ApprovalRequestRepository requests = mock(ApprovalRequestRepository.class);
        when(requests.saveAndFlush(any())).thenAnswer(call -> {
            ApprovalRequest r = call.getArgument(0);
            db.update("INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,requested_by_user_id,requester_active_role,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    tenant, r.getId().getApprovalRequestId(), r.getInstitutionId(), r.getProcessCode(), r.getSubjectType(), r.getSubjectId(),
                    r.getRequestedByUserId(), r.getRequesterActiveRole(), r.getCreatedBy(), r.getUpdatedBy());
            return r;
        });
        ApprovalStepRepository steps = mock(ApprovalStepRepository.class);
        when(steps.save(any())).thenAnswer(call -> {
            ApprovalStep s = call.getArgument(0);
            db.update("INSERT INTO app.approval_step(tenant_id,approval_step_id,approval_request_id,step_no,approver_role_code,created_by,updated_by) VALUES (?,?,?,?,?,?,?)",
                    tenant, UUID.randomUUID(), s.getApprovalRequestId(), s.getStepNo(), s.getApproverRoleCode(), s.getCreatedBy(), s.getUpdatedBy());
            return s;
        });
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(db);
        return new Services(new FeeAssignmentService(named, permissions, audit), new FeeReadService(named, permissions),
                new FeeReceiptService(named, permissions), new ConcessionService(named, permissions, requests, steps, audit),
                new ConcessionApprovalOutcomeHandler(named, audit, new FeeCredits(named, mock(InstallmentSettlementPort.class))),
                new OfflinePaymentService(named, permissions, audit, mock(InstallmentSettlementPort.class)));
    }

    private boolean allowed(RbacPrincipal who, String action, RbacScope scope) {
        return rights.getOrDefault(who.userAccountId(), Set.of()).contains(action)
                && places.get(who.userAccountId()).equals(scope.institutionId());
    }

    private void see(UUID... places) { see(jdbc, tenant, places); }
    private static void see(JdbcTemplate db, UUID tenant, UUID... places) {
        db.queryForList("SELECT set_config('app.tenant_id',?,true),set_config('app.institution_scope','LIST',true),set_config('app.institution_ids',?,true)",
                tenant.toString(), String.join(",", java.util.Arrays.stream(places).map(UUID::toString).toList()));
    }
    private void asApplication() { jdbc.execute("SET LOCAL ROLE edu_app"); }
    private void asOwner() { jdbc.execute("RESET ROLE"); }

    private Student student(UUID place, String name) {
        UUID profile = UUID.randomUUID(), account = UUID.randomUUID(), by = accountant.userAccountId();
        jdbc.update("INSERT INTO app.student_profile(tenant_id,student_profile_id,institution_id,student_code,full_name,created_by,updated_by) VALUES (?,?,?,?,?,?,?)",
                tenant, profile, place, "S-" + ++number, name, by, by);
        jdbc.update("INSERT INTO app.student_fee_account(tenant_id,student_fee_account_id,student_profile_id,created_by,updated_by) VALUES (?,?,?,?,?)",
                tenant, account, profile, by, by);
        return new Student(profile, account);
    }

    /** A student of the school with two instalments of 500.00 (Tuition 450, Lab 50 each), charged to the ledger. */
    private Student withFees(String name) {
        Student student = student(school, name);
        UUID enrollment = UUID.randomUUID(), by = accountant.userAccountId();
        jdbc.update("INSERT INTO app.student_enrollment(tenant_id,enrollment_id,student_profile_id,institution_id,academic_session_id,section_id,started_on,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?)",
                tenant, enrollment, student.profile(), school, session, section, today.minusMonths(5), by, by);
        rights.put(accountant.userAccountId(), Set.of("LEDGER_VIEW", "RECEIPT_DOWNLOAD", "CONCESSION_REQUEST", "PAYMENT_OFFLINE_RECORD", "FEE_STRUCTURE_CREATE"));
        on.fees().assign(tenant, accountant, structure, new FeeAssignmentService.FeeAssignmentRequest(List.of(enrollment)));
        return student;
    }

    private void parent(Student child, TenantPrincipal who, boolean primary) {
        UUID guardian = UUID.randomUUID(), by = accountant.userAccountId();
        jdbc.update("INSERT INTO app.guardian_profile(tenant_id,guardian_profile_id,user_account_id,full_name,mobile,created_by,updated_by) VALUES (?,?,?,'Parent',?,?,?)",
                tenant, guardian, who.userAccountId(), "+9198" + String.format("%08d", ++number), by, by);
        jdbc.update("INSERT INTO app.student_guardian_link(tenant_id,student_guardian_link_id,student_profile_id,guardian_profile_id,relationship,is_primary,status,created_by,updated_by) VALUES (?,?,?,?,'OTHER',?,'ACTIVE',?,?)",
                tenant, UUID.randomUUID(), child.profile(), guardian, primary, by, by);
    }

    private UUID instalment(Student student, int no) {
        return jdbc.queryForObject("SELECT student_installment_id FROM app.student_installment WHERE student_fee_account_id=? AND installment_no=?",
                UUID.class, student.account(), no);
    }

    private UUID pay(Student student, int no) {
        UUID id = instalment(student, no);
        BigDecimal due = jdbc.queryForObject("SELECT net_due FROM app.v_installment_net_due WHERE student_installment_id=?", BigDecimal.class, id);
        return (UUID) on.payments().record(tenant, accountant, new OfflinePaymentService.OfflinePaymentRequest(
                student.account(), List.of(id), "CASH", due, "it-" + UUID.randomUUID(), null, null, null)).get("paymentId");
    }

    private Map<String, Object> ask(Services with, Student student, int no, String head, String amount) {
        TenantContext.set(tenant, null, null, "LIST", Set.of(school), "SCHOOL_ACCOUNTANT", null);
        try {
            return with.concessions().request(tenant, accountant, new ConcessionService.ConcessionRequest(
                    student.account(), instalment(student, no), heads.get(head), new BigDecimal(amount), "Family lost income"));
        } finally {
            TenantContext.clear();
        }
    }
    private Map<String, Object> ask(Student student, int no, String head, String amount) { return ask(on, student, no, head, amount); }

    private void decide(Map<String, Object> asked, boolean approve, String remark) {
        jdbc.update("UPDATE app.approval_step SET decision=?,acted_by_user_id=?,acted_active_role='MANAGEMENT',decided_at=now(),remark=?,updated_by=? WHERE approval_request_id=?",
                approve ? "APPROVED" : "REJECTED", principal.userAccountId(), remark, principal.userAccountId(), asked.get("approvalRequestId"));
        on.decisions().apply(tenant, ApprovalRequest.builder().id(new ApprovalRequestId(tenant, (UUID) asked.get("approvalRequestId")))
                .institutionId(school).processCode("CONCESSION").subjectType("CONCESSION").subjectId((UUID) asked.get("concessionId")).build(),
                approve, principal.userAccountId());
    }

    private void lockThisMonth() {
        UUID by = principal.userAccountId();
        jdbc.update("INSERT INTO app.financial_period_lock(tenant_id,period_lock_id,institution_id,period_month,lock_state,locked_by,locked_at,created_by,updated_by) VALUES (?,?,?,date_trunc('month',current_date)::date,'LOCKED',?,now(),?,?)",
                tenant, UUID.randomUUID(), school, by, by, by);
    }

    private void line(Student student, String type, String direction, String amount, UUID payment, UUID instalment, UUID credit, UUID reverses) {
        jdbc.update("""
            INSERT INTO app.ledger_entry(tenant_id,ledger_entry_id,institution_id,student_fee_account_id,academic_session_id,financial_year,posting_date,
              entry_type,direction,amount,payment_id,student_installment_id,credit_application_id,reverses_entry_id,created_at,created_by,updated_by,updated_at)
            VALUES (?,?,?,?,?,2026,current_date,?,?,?,?,?,?,?,clock_timestamp(),?,?,clock_timestamp())
            """, tenant, UUID.randomUUID(), school, student.account(), session, type, direction, new BigDecimal(amount), payment, instalment, credit, reverses,
                accountant.userAccountId(), accountant.userAccountId());
    }

    private UUID oldReceipt(Student student, String label, int year, String issuedAt, String amount) {
        UUID payment = UUID.randomUUID(), by = accountant.userAccountId();
        jdbc.update("""
            INSERT INTO app.payment(tenant_id,payment_id,institution_id,student_fee_account_id,method,quoted_amount,amount,status,request_key,confirmed_via,
              marked_by_user_id,allocated_amount,credit_added_amount,paid_at,created_by,updated_by)
            VALUES (?,?,?,?,'CASH',?,?,'PAID',?,'OFFLINE_ENTRY',?,0,?,?::timestamptz,?,?)
            """, tenant, payment, school, student.account(), new BigDecimal(amount), new BigDecimal(amount), "old-" + payment, by, new BigDecimal(amount), issuedAt, by, by);
        jdbc.update("INSERT INTO app.receipt(tenant_id,receipt_id,institution_id,payment_id,financial_year,receipt_number,receipt_label,amount,issued_at,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?::timestamptz,?,?)",
                tenant, UUID.randomUUID(), school, payment, year, Integer.parseInt(label.split("/")[1]), label, new BigDecimal(amount), issuedAt, by, by);
        return payment;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Map<String, Object> ledger, String key) { return (List<Map<String, Object>>) ledger.get(key); }
    @SuppressWarnings("unchecked")
    private static Map<String, Object> balance(Map<String, Object> ledger) { return (Map<String, Object>) ledger.get("balance"); }
    private static List<String> values(List<Map<String, Object>> rows, String key) { return rows.stream().map(row -> String.valueOf(row.get(key))).toList(); }

    // ---------------------------------------------------------------- student account

    @Test
    void theAccountShowsItemInstalmentReceiptAndTheRunningBalance() {
        Student student = withFees("Asha");
        asApplication();
        UUID payment = pay(student, 1);
        Map<String, Object> ledger = on.reads().getStudentLedger(tenant, accountant, student.account());
        List<Map<String, Object>> lines = rows(ledger, "entries");
        assertThat(lines).hasSize(5);
        assertThat(lines.subList(0, 4)).extracting(l -> l.get("feeItemName") + " " + l.get("installmentNumber"))
                .containsExactly("Lab 1", "Tuition 1", "Lab 2", "Tuition 2");
        assertThat(values(lines, "runningBalance")).containsExactly("50.00", "500.00", "550.00", "1000.00", "500.00");
        assertThat(lines.get(4)).containsEntry("paymentId", payment).containsEntry("receiptStatus", "ISSUED")
                .extracting("receiptLabel").asString().endsWith("/1");
        assertThat(balance(ledger)).containsEntry("signedBalance", new BigDecimal("500.00"))
                .containsEntry("olderFeesNotListed", false);
        assertThat((BigDecimal) balance(ledger).get("stillToPay")).isEqualByComparingTo("500");
        assertThat((BigDecimal) balance(ledger).get("overdue")).as("the overdue instalment is paid").isEqualByComparingTo("0");
        assertThat(on.reads().listInvoices(tenant, accountant, student.account())).extracting(i -> i.get("receiptPaymentId"))
                .containsExactly(payment, null);
        assertThat(on.reads().listInstitutionInvoices(tenant, accountant, school, "Asha")).extracting(i -> i.get("receiptPaymentId"))
                .containsExactly(payment, null);
    }

    @Test
    void anAccountWithNoEntriesIsFoundAndIsEmpty() {
        Student student = student(school, "New_100% Child");
        asApplication();
        assertThat(on.reads().findFeeAccounts(tenant, accountant, school, "new_100%")).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("accountId", student.account()));
        assertThat(on.reads().findFeeAccounts(tenant, accountant, school, "newx100")).isEmpty();
        Map<String, Object> ledger = on.reads().getStudentLedger(tenant, accountant, student.account());
        assertThat(rows(ledger, "entries")).isEmpty();
        assertThat(rows(ledger, "libraryFines")).isEmpty();
        assertThat((BigDecimal) balance(ledger).get("signedBalance")).isEqualByComparingTo("0");
    }

    @Test
    void creditIsShownAndSettlingWithItKeepsTheBalance() {
        Student student = withFees("Asha");
        UUID payment = oldReceipt(student, "R26/900", 2026, today + "T10:00:00+05:30", "0.01");
        line(student, "CREDIT_ADDED", "CREDIT", "600.00", payment, null, null, null);
        assertThat(balance(on.reads().getStudentLedger(tenant, accountant, student.account())))
                .containsEntry("creditBalance", new BigDecimal("600.00")).containsEntry("signedBalance", new BigDecimal("400.00"));

        UUID credit = UUID.randomUUID(), first = instalment(student, 1);
        jdbc.update("INSERT INTO app.credit_application(tenant_id,credit_application_id,institution_id,student_fee_account_id,student_installment_id,amount,created_by,updated_by) VALUES (?,?,?,?,?,500,?,?)",
                tenant, credit, school, student.account(), first, accountant.userAccountId(), accountant.userAccountId());
        line(student, "CREDIT_CONSUMED", "DEBIT", "500.00", null, first, credit, null);
        line(student, "CREDIT_APPLIED", "CREDIT", "500.00", null, first, credit, null);
        jdbc.update("UPDATE app.student_installment SET status='PAID',settled_by='CREDIT',paid_at=now() WHERE student_installment_id=?", first);
        asApplication();
        Map<String, Object> ledger = on.reads().getStudentLedger(tenant, accountant, student.account());
        assertThat(balance(ledger)).containsEntry("creditBalance", new BigDecimal("100.00")).containsEntry("signedBalance", new BigDecimal("400.00"));
        assertThat((BigDecimal) balance(ledger).get("stillToPay")).isEqualByComparingTo("500");
        assertThat(rows(ledger, "entries").getLast()).containsEntry("entryType", "CREDIT_APPLIED").containsEntry("installmentNumber", 1)
                .containsEntry("runningBalance", new BigDecimal("400.00"));
    }

    @Test
    void aReversalSaysWhatWasTakenBackAndAnOldAccountIsMarked() {
        Student student = withFees("Asha");
        Map<String, Object> charge = jdbc.queryForMap("SELECT ledger_entry_id, amount, student_installment_id FROM app.ledger_entry WHERE student_fee_account_id=? ORDER BY amount LIMIT 1", student.account());
        line(student, "REVERSAL", "CREDIT", charge.get("amount").toString(), null, (UUID) charge.get("student_installment_id"), null, (UUID) charge.get("ledger_entry_id"));
        asApplication();
        Map<String, Object> ledger = on.reads().getStudentLedger(tenant, accountant, student.account());
        assertThat(rows(ledger, "entries").getLast()).containsEntry("reversedEntryType", "CHARGE").containsEntry("runningBalance", new BigDecimal("950.00"));

        // Fees given before the ledger got charges (UD-41): instalments without a line.
        asOwner();
        Student old = student(school, "Old");
        UUID assignment = UUID.randomUUID(), by = accountant.userAccountId(), enrollment = UUID.randomUUID();
        jdbc.update("INSERT INTO app.student_enrollment(tenant_id,enrollment_id,student_profile_id,institution_id,academic_session_id,section_id,started_on,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?)",
                tenant, enrollment, old.profile(), school, session, section, today.minusMonths(5), by, by);
        jdbc.update("""
            INSERT INTO app.fee_assignment(tenant_id,fee_assignment_id,institution_id,student_fee_account_id,enrollment_id,fee_structure_id,effective_from,created_by,updated_by)
            VALUES (?,?,?,?,?,?,?,?,?)""", tenant, assignment, school, old.account(), enrollment, structure, today, by, by);
        jdbc.update("INSERT INTO app.student_installment(tenant_id,student_installment_id,institution_id,student_fee_account_id,fee_assignment_id,installment_no,due_date,billed_amount,created_by,updated_by) VALUES (?,?,?,?,?,1,?,250,?,?)",
                tenant, UUID.randomUUID(), school, old.account(), assignment, today.minusDays(1), by, by);
        asApplication();
        Map<String, Object> oldBalance = balance(on.reads().getStudentLedger(tenant, accountant, old.account()));
        assertThat(oldBalance).containsEntry("olderFeesNotListed", true);
        assertThat((BigDecimal) oldBalance.get("overdue")).isEqualByComparingTo("250");
    }

    @Test
    void libraryFinesAreListedWithWhereTheyAreCollected() {
        Student student = withFees("Asha");
        UUID book = UUID.randomUUID(), onAccount = UUID.randomUUID();
        jdbc.update("INSERT INTO app.library_catalog(id,tenant_id,institution_id,title) VALUES (?,?,?,'Late book')", book, tenant, school);
        for (UUID fine : List.of(onAccount, UUID.randomUUID())) {
            UUID loan = UUID.randomUUID();
            jdbc.update("INSERT INTO app.book_circulation(id,tenant_id,institution_id,book_id,borrower_student_profile_id,borrower_role,due_date) VALUES (?,?,?,?,?,'STUDENT',current_date-5)",
                    loan, tenant, school, book, student.profile());
            jdbc.update("INSERT INTO app.library_fine(id,tenant_id,institution_id,circulation_id,amount) VALUES (?,?,?,?,50)", fine, tenant, school, loan);
        }
        asApplication();
        assertThat(on.fees().postLibraryFine(tenant, school, student.profile(), new BigDecimal("50"), onAccount, accountant.userAccountId()))
                .isEqualTo(FeeAssignmentService.LibraryFinePosting.POSTED);
        Map<String, Object> ledger = on.reads().getStudentLedger(tenant, accountant, student.account());
        assertThat(rows(ledger, "libraryFines")).hasSize(2).allSatisfy(fine -> assertThat(fine)
                .containsEntry("bookTitle", "Late book").containsEntry("onFeeAccount", onAccount.equals(fine.get("fineId"))));
        assertThat(rows(ledger, "entries").getLast()).containsEntry("libraryFine", true);
        // The fine has its own instalment. The library item is not in the fee structure, so it cannot get a discount.
        assertThatThrownBy(() -> ask(student, 3, "Library", "10")).hasMessageContaining("not part of the student's fees");
    }

    @Test
    void onlyThePrimaryParentAndStaffOfTheSchoolSeeAnAccount() {
        Student child = withFees("Asha"), other = withFees("Ravi"), elsewhere = student(otherSchool, "Far");
        parent(child, mother, true);
        parent(child, father, false);
        parent(other, stranger, true);
        asApplication();
        assertThat(rows(on.reads().getStudentLedger(tenant, mother, child.account()), "entries")).hasSize(4);
        for (TenantPrincipal who : List.of(father, stranger, otherAccountant, clerk)) {
            assertThatThrownBy(() -> on.reads().getStudentLedger(tenant, who, child.account())).isInstanceOf(UnauthorizedException.class);
        }
        assertThatThrownBy(() -> on.reads().getStudentLedger(tenant, accountant, elsewhere.account())).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> on.reads().findFeeAccounts(tenant, accountant, otherSchool, "")).isInstanceOf(UnauthorizedException.class);
        // Row security: from another school's or tenant's connection the account does not even exist.
        see(otherSchool);
        assertThatThrownBy(() -> on.reads().getStudentLedger(tenant, otherAccountant, child.account())).isInstanceOf(ResourceNotFoundException.class);
        see(jdbc, UUID.randomUUID(), school);
        assertThatThrownBy(() -> on.reads().getStudentLedger(tenant, accountant, child.account())).isInstanceOf(ResourceNotFoundException.class);
    }

    // ---------------------------------------------------------------- receipts

    @Test
    void receiptsAreFoundAgainAcrossYearsAndByDateInIndia() {
        Student student = withFees("Asha"), other = withFees("Ravi");
        oldReceipt(student, "R25/1", 2025, "2026-03-31T23:30:00+05:30", "10.00");
        oldReceipt(student, "R26/1", 2026, "2026-04-01T00:10:00+05:30", "0.01");
        oldReceipt(other, "R26/2", 2026, "2026-04-02T12:00:00+05:30", "20.00");
        asApplication();
        assertThat(values(receipts(null, null, null), "receiptLabel")).containsExactly("R26/2", "R26/1", "R25/1");
        assertThat(values(receipts("r25/1", null, null), "receiptLabel")).containsExactly("R25/1");
        assertThat(values(receipts("asha", null, null), "receiptLabel")).containsExactly("R26/1", "R25/1");
        assertThat(values(receipts(null, null, LocalDate.of(2026, 3, 31)), "receiptLabel")).containsExactly("R25/1");
        assertThat(receipts(null, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1))).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("receiptLabel", "R26/1").containsEntry("amount", new BigDecimal("0.01")));
        assertThatThrownBy(() -> receipts(null, LocalDate.of(2026, 4, 2), LocalDate.of(2026, 4, 1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> on.receipts().listInstitutionReceipts(tenant, accountant, otherSchool, null, null, null)).isInstanceOf(UnauthorizedException.class);
    }

    private List<Map<String, Object>> receipts(String q, LocalDate from, LocalDate to) {
        return on.receipts().listInstitutionReceipts(tenant, accountant, school, q, from, to);
    }

    @Test
    void aReceiptOpensForTheRightPeopleOnly() throws Exception {
        Student child = withFees("Asha ಆಶಾ"), other = withFees("Ravi");
        parent(child, mother, true);
        parent(child, father, false);
        parent(other, stranger, true);
        asApplication();
        UUID payment = pay(child, 1);
        for (TenantPrincipal who : List.of(accountant, principal, clerk, mother)) {
            assertThat(on.receipts().getReceipt(tenant, who, payment)).containsEntry("amount", new BigDecimal("500.00"))
                    .containsEntry("studentName", "Asha ಆಶಾ").doesNotContainKeys("studentProfileId", "institutionId");
        }
        for (TenantPrincipal who : List.of(father, stranger, otherAccountant)) {
            assertThatThrownBy(() -> on.receipts().getReceipt(tenant, who, payment)).isInstanceOf(UnauthorizedException.class);
            assertThatThrownBy(() -> on.receipts().getReceiptPdf(tenant, who, payment)).isInstanceOf(UnauthorizedException.class);
        }
        // RECEIPT_DOWNLOAD of a parent never opens the list of the school.
        assertThatThrownBy(() -> on.receipts().listInstitutionReceipts(tenant, mother, school, null, null, null)).isInstanceOf(UnauthorizedException.class);
        assertThat(on.receipts().listInstitutionReceipts(tenant, clerk, school, null, null, null)).hasSize(1);
        assertThat(on.receipts().listMyReceipts(tenant, mother)).singleElement().satisfies(row -> assertThat(row).containsEntry("paymentId", payment));
        assertThat(on.receipts().listMyReceipts(tenant, father)).isEmpty();
        assertThat(on.receipts().listMyReceipts(tenant, stranger)).isEmpty();

        FeeReceiptService.ReceiptFile file = on.receipts().getReceiptPdf(tenant, mother, payment);
        assertThat(file.fileName()).matches("receipt-R\\d\\d-1\\.pdf");
        try (PDDocument pdf = Loader.loadPDF(file.content())) { assertThat(pdf.getNumberOfPages()).isEqualTo(1); }
    }

    @Test
    void aCancelledReceiptIsListedButNeverOpened() {
        Student student = withFees("Asha");
        asApplication();
        UUID payment = pay(student, 1);
        asOwner();
        UUID approval = jdbc.queryForObject("SELECT approval_request_id FROM app.approval_request WHERE tenant_id=? LIMIT 1", UUID.class, tenant);
        jdbc.update("UPDATE app.receipt SET status='VOID',void_reason='Wrong student',void_approval_request_id=?,voided_at=now() WHERE payment_id=?", approval, payment);
        asApplication();
        assertThat(receipts(null, null, null)).singleElement().satisfies(row -> assertThat(row).containsEntry("status", "VOID"));
        assertThatThrownBy(() -> on.receipts().getReceipt(tenant, accountant, payment)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> on.receipts().getReceiptPdf(tenant, accountant, payment)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(rows(on.reads().getStudentLedger(tenant, accountant, student.account()), "entries").getLast()).containsEntry("receiptStatus", "VOID");
        assertThat(on.reads().listInvoices(tenant, accountant, student.account()).getFirst().get("receiptPaymentId")).isNull();
    }

    // ---------------------------------------------------------------- discounts

    @Test
    void waitingDiscountsNeverAddUpToMoreThanIsDue() {
        Student student = withFees("Asha");
        asApplication();
        assertThatThrownBy(() -> ask(student, 1, "Tuition", "500.01")).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("more than what is still to pay").hasMessageContaining("₹500.00");
        assertThatThrownBy(() -> ask(student, 1, "Tuition", "0.001")).hasMessageContaining("2 digits");
        assertThatThrownBy(() -> ask(student, 1, "Library", "10")).hasMessageContaining("not part of the student's fees");
        Map<String, Object> first = ask(student, 1, "Tuition", "499.99");
        assertThat(on.concessions().options(tenant, accountant, instalment(student, 1)))
                .containsEntry("availableAmount", new BigDecimal("0.01")).containsEntry("waitingAmount", new BigDecimal("499.99"))
                .containsEntry("monthLocked", false)
                .extracting("feeItems").asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST).hasSize(2);
        assertThatThrownBy(() -> ask(student, 1, "Lab", "0.02")).hasMessageContaining("₹499.99 are already waiting").hasMessageContaining("at most ₹0.01");
        Map<String, Object> second = ask(student, 1, "Lab", "0.01");
        decide(first, true, null);
        decide(second, true, null);
        assertThat(on.reads().listInvoices(tenant, accountant, student.account()).getFirst())
                .containsEntry("concessionAmount", new BigDecimal("500.00")).containsEntry("status", "PAID")
                .satisfies(row -> assertThat((BigDecimal) row.get("outstandingAmount")).isZero());
        assertThatThrownBy(() -> ask(student, 1, "Lab", "0.01")).isInstanceOf(BusinessRuleViolationException.class);
        // A rejected request gives its amount back.
        decide(ask(student, 2, "Tuition", "500"), false, "Not now");
        assertThat(ask(student, 2, "Tuition", "500.00")).containsEntry("status", "REQUESTED");
    }

    @Test
    void theListShowsWhoDecidesAndWhyItWasRejected() {
        Student student = withFees("Asha");
        asApplication();
        ask(student, 1, "Tuition", "10");
        decide(ask(student, 2, "Lab", "20"), false, "Ask again in June");
        List<Map<String, Object>> all = on.concessions().list(tenant, principal, school, null, "", null);
        assertThat(all).hasSize(2);
        assertThat(on.concessions().list(tenant, accountant, school, "REJECTED", "asha", student.account())).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("rejectReason", "Ask again in June").containsEntry("decidedByName", "Principal Rao")
                        .containsEntry("feeItemName", "Lab").containsEntry("installmentNumber", 2).containsEntry("reason", "Family lost income"));
        assertThat(on.concessions().list(tenant, accountant, school, "REQUESTED", null, null)).singleElement()
                .satisfies(row -> assertThat(row.get("rejectReason")).isNull());
        for (TenantPrincipal who : List.of(clerk, mother, otherAccountant)) {
            assertThatThrownBy(() -> on.concessions().list(tenant, who, school, null, null, null)).isInstanceOf(UnauthorizedException.class);
        }
        assertThatThrownBy(() -> on.concessions().options(tenant, otherAccountant, instalment(student, 1))).isInstanceOf(UnauthorizedException.class);
        ArgumentCaptor<AuditEntry> entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit, org.mockito.Mockito.times(3)).record(entry.capture());
        assertThat(entry.getAllValues()).allSatisfy(e -> assertThat(e.institutionId()).isEqualTo(school))
                .extracting(AuditEntry::actionCode).containsExactly("CONCESSION_REQUEST", "CONCESSION_REQUEST", "CONCESSION_APPROVE");
    }

    @Test
    void anInstalmentPaidWhileTheRequestWaitsCannotTakeTheDiscount() {
        Student student = withFees("Asha");
        asApplication();
        Map<String, Object> asked = ask(student, 1, "Tuition", "10");
        pay(student, 1);
        assertThat(on.concessions().list(tenant, accountant, school, null, null, null)).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("installmentStatus", "PAID").containsEntry("status", "REQUESTED"));
        assertThatThrownBy(() -> decide(asked, true, null)).hasMessageContaining("not unpaid any more");
        assertThatThrownBy(() -> ask(student, 1, "Tuition", "10")).hasMessageContaining("already paid");
    }

    @Test
    void aLockedMonthIsToldBeforeAskingAndStopsTheApproval() {
        Student student = withFees("Asha");
        lockThisMonth();
        asApplication();
        assertThat(on.concessions().options(tenant, accountant, instalment(student, 1))).containsEntry("monthLocked", true);
        Map<String, Object> asked = ask(student, 1, "Tuition", "10");
        assertThatThrownBy(() -> decide(asked, true, null)).hasMessageContaining("accounts are locked").hasMessageContaining("keeps waiting");
    }

    @Test
    void twoRequestsAtTheSameMomentAreCheckedOneAfterTheOther() throws Exception {
        Student student = withFees("Asha");
        connection.commit();
        try (Connection second = open()) {
            JdbcTemplate other = new JdbcTemplate(new SingleConnectionDataSource(second, true));
            Services rival = services(other);
            see(school);
            asApplication();
            see(other, tenant, school);
            other.execute("SET LOCAL ROLE edu_app");
            UUID first = instalment(student, 1);
            ask(student, 1, "Tuition", "400");
            List<Throwable> refused = new ArrayList<>();
            CompletableFuture<Void> waiting = CompletableFuture.runAsync(() -> {
                TenantContext.set(tenant, null, null, "LIST", Set.of(school), "SCHOOL_ACCOUNTANT", null);
                try {
                    rival.concessions().request(tenant, accountant, new ConcessionService.ConcessionRequest(
                            student.account(), first, heads.get("Tuition"), new BigDecimal("400"), "Twice"));
                } catch (RuntimeException ex) {
                    refused.add(ex);
                } finally {
                    TenantContext.clear();
                }
            });
            assertThatThrownBy(() -> waiting.get(1, TimeUnit.SECONDS)).as("the second request waits for the first")
                    .isInstanceOf(java.util.concurrent.TimeoutException.class);
            connection.commit();
            waiting.get(20, TimeUnit.SECONDS);
            second.rollback();
            assertThat(refused).singleElement().satisfies(ex -> assertThat(ex).hasMessageContaining("at most ₹100.00 more"));
        } finally {
            connection.rollback();
            jdbc.execute("SET LOCAL session_replication_role = replica");
            for (String table : jdbc.queryForList("""
                    SELECT c.oid::regclass::text FROM pg_class c JOIN pg_attribute a ON a.attrelid=c.oid AND a.attname='tenant_id' AND NOT a.attisdropped
                     WHERE c.relnamespace='app'::regnamespace AND c.relkind IN ('r','p') AND NOT c.relispartition
                    """, String.class)) {
                jdbc.update("DELETE FROM " + table + " WHERE tenant_id=?", tenant);
            }
            connection.commit();
        }
    }
}
