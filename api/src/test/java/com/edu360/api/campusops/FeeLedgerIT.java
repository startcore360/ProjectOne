package com.edu360.api.campusops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import com.edu360.api.academic.ExaminationService;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.finance.ConcessionApprovalOutcomeHandler;
import com.edu360.api.finance.FeeAssignmentService;
import com.edu360.api.finance.FeeCredits;
import com.edu360.api.finance.FeeReadService;
import com.edu360.api.finance.OfflinePaymentService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;

/**
 * Fee charges, hall tickets, library fines and charge reversals on a real Postgres (UD-42, UD-43).
 *
 * The test data is written by the login user, then every service call runs as the application role edu_app with row
 * security on, so a missing database right fails here. All of it is one transaction that is rolled back.
 * Run: set EDU360_T10_JDBC_URL, _USER and _PASSWORD (a superuser of a database with all migrations), then
 * mvnw -Dtest=FeeLedgerIT test
 */
@EnabledIfEnvironmentVariable(named = "EDU360_T10_JDBC_URL", matches = ".+")
class FeeLedgerIT {
    private final UUID tenant = UUID.randomUUID(), school = UUID.randomUUID(), staff = UUID.randomUUID(), approver = UUID.randomUUID();
    private final UUID session = UUID.randomUUID(), schoolClass = UUID.randomUUID(), section = UUID.randomUUID();
    private final UUID policy = UUID.randomUUID(), structure = UUID.randomUUID();
    private final TenantPrincipal user = new TenantPrincipal(tenant, staff, UserType.STAFF, "Accountant", false);
    private final LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
    private Connection connection;
    private JdbcTemplate jdbc;
    private FeeAssignmentService fees;
    private CampusOperationsService campus;
    private C8FeeAccountExtraChargeAdapter port;
    private ExaminationService exams;
    private FeeReadService reads;
    private OfflinePaymentService payments;
    private int number;

    private record Student(UUID profile, UUID enrollment) {}

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection(System.getenv("EDU360_T10_JDBC_URL"),
                System.getenv("EDU360_T10_JDBC_USER"), System.getenv("EDU360_T10_JDBC_PASSWORD"));
        connection.setAutoCommit(false);
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
        when(permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.allow());
        AuditLogService audit = mock(AuditLogService.class);
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        fees = new FeeAssignmentService(named, permissions, audit);
        port = new C8FeeAccountExtraChargeAdapter(fees);
        campus = new CampusOperationsService(jdbc, permissions, audit);
        ReflectionTestUtils.setField(campus, "feeAccountExtraChargePort", port);
        payments = new OfflinePaymentService(named, permissions, audit, new LibraryFineSettlement(jdbc, port));
        exams = new ExaminationService(jdbc, permissions);
        reads = new FeeReadService(named, permissions);

        jdbc.queryForList("SELECT set_config('app.tenant_id',?,true),set_config('app.institution_scope','LIST',true),set_config('app.institution_ids',?,true)",
                tenant.toString(), school.toString());
        jdbc.update("INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES (?,'STANDALONE_SCHOOL')", tenant);
        for (UUID account : List.of(staff, approver)) {
            jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,'STAFF','Staff',?,'ACTIVE',?,?)",
                    tenant, account, account + "@example.test", staff, staff);
        }
        jdbc.update("INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,status,created_by,updated_by) VALUES (?,?,'SCHOOL','SCH01','School','DRAFT',?,?)",
                tenant, school, staff, staff);
        jdbc.update("INSERT INTO app.academic_session(tenant_id,academic_session_id,institution_id,session_label,start_date,end_date,academic_year,status,created_by,updated_by) VALUES (?,?,?,'Year',?,?,?,'ACTIVE',?,?)",
                tenant, session, school, today.minusMonths(6), today.plusMonths(5), today.getYear(), staff, staff);
        jdbc.update("INSERT INTO app.school_class(tenant_id,class_id,institution_id,display_order,class_name,created_by,updated_by) VALUES (?,?,?,8,'Class 8',?,?)",
                tenant, schoolClass, school, staff, staff);
        jdbc.update("INSERT INTO app.section(tenant_id,section_id,institution_id,academic_session_id,class_id,section_name,created_by,updated_by) VALUES (?,?,?,?,?,'A',?,?)",
                tenant, section, school, session, schoolClass, staff, staff);
        jdbc.update("INSERT INTO app.fee_policy(tenant_id,fee_policy_id,owner_kind,institution_id,version_no,policy_name,status,published_by,published_at,effective_from,created_by,updated_by) VALUES (?,?,'PRINCIPAL',?,1,'Policy','PUBLISHED',?,now(),?,?,?)",
                tenant, policy, school, staff, today.minusMonths(6), staff, staff);
        head("Tuition", "ACADEMIC");
        head("Lab", "ACADEMIC");
        head("Bus", "TRANSPORT");
        jdbc.update("INSERT INTO app.library_member_fine_policy(id,tenant_id,institution_id,member_type,grace_period_days,daily_amount,maximum_amount,max_renewals,updated_by) VALUES (?,?,?,'STUDENT',0,10,100,2,?)",
                UUID.randomUUID(), tenant, school, staff);
    }

    @AfterEach
    void undoEverything() throws Exception {
        connection.rollback();
        connection.close();
    }

    private UUID head(String name, String type) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.fee_head(tenant_id,fee_head_id,fee_head_code,fee_head_name,category,created_by,updated_by) VALUES (?,?,?,?,?,?,?)",
                tenant, id, name.toUpperCase().replace(' ', '_'), name, type, staff, staff);
        jdbc.update("INSERT INTO app.fee_head_rule(tenant_id,fee_head_rule_id,fee_policy_id,fee_head_id,min_amount,max_amount,created_by,updated_by) VALUES (?,?,?,?,0,99999,?,?)",
                tenant, UUID.randomUUID(), policy, id, staff, staff);
        return id;
    }

    /** Three heads of 100.00 each (so thirds have to be rounded), paid as 100.01 and 199.99. */
    private void approvedFees(LocalDate firstDue) {
        jdbc.update("INSERT INTO app.fee_structure(tenant_id,fee_structure_id,institution_id,academic_session_id,class_id,fee_policy_id,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)",
                tenant, structure, school, session, schoolClass, policy, staff, staff);
        jdbc.update("""
            INSERT INTO app.fee_structure_line(tenant_id,fee_structure_line_id,institution_id,fee_structure_id,fee_head_id,amount,created_by,updated_by)
            SELECT tenant_id,gen_random_uuid(),?,?,fee_head_id,100,?,? FROM app.fee_head WHERE tenant_id=? AND category<>'LIBRARY'
            """, school, structure, staff, staff, tenant);
        for (int no = 1; no <= 2; no++) {
            jdbc.update("INSERT INTO app.fee_structure_installment(tenant_id,installment_template_id,institution_id,fee_structure_id,installment_no,due_date,amount,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?)",
                    tenant, UUID.randomUUID(), school, structure, no, no == 1 ? firstDue : today.plusMonths(3),
                    new BigDecimal(no == 1 ? "100.01" : "199.99"), staff, staff);
        }
        UUID approval = approval("FEE_STRUCTURE", structure);
        jdbc.update("UPDATE app.fee_structure SET status='PENDING_APPROVAL',approval_request_id=? WHERE fee_structure_id=?", approval, structure);
        jdbc.update("UPDATE app.fee_structure SET status='LIVE' WHERE fee_structure_id=?", structure);
    }

    private UUID approval(String subjectType, UUID subject) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.approval_request(tenant_id,approval_request_id,institution_id,process_code,subject_type,subject_id,requested_by_user_id,requester_active_role,created_by,updated_by) VALUES (?,?,?,'LIBRARY_FINE_WAIVER',?,?,?,'LIBRARY_ADMIN',?,?)",
                tenant, id, school, subjectType, subject, staff, staff, staff);
        return id;
    }

    private Student student() {
        Student student = new Student(UUID.randomUUID(), UUID.randomUUID());
        jdbc.update("INSERT INTO app.student_profile(tenant_id,student_profile_id,institution_id,student_code,full_name,created_by,updated_by) VALUES (?,?,?,?,'Student',?,?)",
                tenant, student.profile(), school, "S-" + ++number, staff, staff);
        jdbc.update("INSERT INTO app.student_enrollment(tenant_id,enrollment_id,student_profile_id,institution_id,academic_session_id,section_id,started_on,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?)",
                tenant, student.enrollment(), student.profile(), school, session, section, today.minusMonths(5), staff, staff);
        return student;
    }

    private void lockThisMonth() {
        jdbc.update("INSERT INTO app.financial_period_lock(tenant_id,period_lock_id,institution_id,period_month,lock_state,locked_by,locked_at,created_by,updated_by) VALUES (?,?,?,?,'LOCKED',?,now(),?,?)",
                tenant, UUID.randomUUID(), school, today.withDayOfMonth(1), staff, staff, staff);
    }

    /** From here on the work is done with the rights of the application, not of the test login. */
    private void asApplication() {
        jdbc.execute("SET LOCAL ROLE edu_app");
        assertThat(jdbc.queryForObject("SELECT current_user::text", String.class)).isEqualTo("edu_app");
    }
    private void asOwner() { jdbc.execute("RESET ROLE"); }

    private Map<String, Object> assign(Student... students) {
        return fees.assign(tenant, user, structure, new FeeAssignmentService.FeeAssignmentRequest(
                java.util.Arrays.stream(students).map(Student::enrollment).toList()));
    }

    private Map<String, Object> returnLateBook(Student student) {
        UUID book = UUID.randomUUID(), loan = UUID.randomUUID();
        jdbc.update("INSERT INTO app.library_catalog(id,tenant_id,institution_id,title) VALUES (?,?,?,'Late book')", book, tenant, school);
        jdbc.update("INSERT INTO app.book_circulation(id,tenant_id,institution_id,book_id,borrower_student_profile_id,borrower_role,due_date) VALUES (?,?,?,?,?,'STUDENT',current_date-5)",
                loan, tenant, school, book, student.profile());
        return campus.returnBook(tenant, user, school, loan);
    }

    private String balance(Student student) {
        return String.valueOf(jdbc.queryForObject("""
            SELECT b.signed_balance FROM app.v_student_fee_balance b JOIN app.student_fee_account a USING (tenant_id,student_fee_account_id)
             WHERE a.student_profile_id=?
            """, BigDecimal.class, student.profile()));
    }

    private int count(String sql, Object... args) { return jdbc.queryForObject("SELECT count(*) " + sql, Integer.class, args); }

    private void payInstallment(Student student, int installmentNo) {
        Map<String, Object> due = jdbc.queryForMap("""
            SELECT d.student_fee_account_id, d.student_installment_id, d.net_due FROM app.v_installment_net_due d
              JOIN app.student_installment si USING (tenant_id,student_installment_id)
              JOIN app.student_fee_account a ON a.student_fee_account_id=si.student_fee_account_id
             WHERE a.student_profile_id=? AND si.installment_no=?
            """, student.profile(), installmentNo);
        payments.record(tenant, user, new OfflinePaymentService.OfflinePaymentRequest(
                (UUID) due.get("student_fee_account_id"), List.of((UUID) due.get("student_installment_id")), "CASH",
                (BigDecimal) due.get("net_due"), "it-" + UUID.randomUUID(), null, null, null));
    }

    private UUID fineOf(Student student) {
        return jdbc.queryForObject("SELECT f.id FROM app.library_fine f JOIN app.book_circulation c ON c.id=f.circulation_id WHERE c.borrower_student_profile_id=?",
                UUID.class, student.profile());
    }

    @Test
    void assigningFeesChargesEachNewInstallmentOnceAndToThePaisa() {
        approvedFees(today.plusDays(20));
        Student first = student(), second = student();
        asApplication();
        assertThat(assign(first)).containsEntry("invoicesCreated", 2);
        assertThat(assign(first)).containsEntry("invoicesCreated", 0);
        assertThat(assign(first, second)).containsEntry("invoicesCreated", 2);

        assertThat(balance(first)).isEqualTo("300.00");
        assertThat(balance(second)).isEqualTo("300.00");
        assertThat(count("FROM app.ledger_entry WHERE entry_type='CHARGE'")).isEqualTo(12);
        assertThat(count("""
            FROM (SELECT si.student_installment_id FROM app.student_installment si JOIN app.ledger_entry l USING (tenant_id,student_installment_id)
                   GROUP BY si.student_installment_id,si.billed_amount HAVING sum(l.amount)<>si.billed_amount) wrong
            """)).isZero();
        assertThat(count("FROM (SELECT 1 FROM app.ledger_entry GROUP BY student_fee_account_id,fee_head_id HAVING sum(amount)<>100) wrong")).isZero();
        assertThat(count("FROM app.v_installment_net_due d JOIN app.student_installment si USING (tenant_id,student_installment_id) WHERE d.net_due<>si.billed_amount"))
                .as("charges do not change what a parent must pay").isZero();
    }

    @Test
    void aLockedMonthRefusesNewChargesButNotARepeat() {
        approvedFees(today.plusDays(20));
        Student first = student(), second = student();
        asApplication();
        assign(first);
        asOwner();
        lockThisMonth();
        asApplication();
        assertThat(assign(first)).containsEntry("invoicesCreated", 0);
        assertThatThrownBy(() -> assign(second)).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("this month's accounts are locked");
    }

    @Test
    void hallTicketsAreHeldForOverdueFeesOnly() {
        approvedFees(today.minusDays(10));
        Student overdue = student(), paid = student(), noAccount = student();
        UUID cycle = UUID.randomUUID();
        jdbc.update("INSERT INTO app.exam_cycle(tenant_id,exam_cycle_id,institution_id,academic_session_id,cycle_name,cycle_type,start_date,end_date,created_by,updated_by) VALUES (?,?,?,?,'Half yearly','MID_TERM',?,?,?,?)",
                tenant, cycle, school, session, today.plusDays(5), today.plusDays(9), staff, staff);
        jdbc.update("INSERT INTO app.hall_ticket_check_policy(tenant_id,hall_ticket_check_policy_id,institution_id,attendance_check_enabled,fee_check_enabled,created_by,updated_by) VALUES (?,?,?,false,true,?,?)",
                tenant, UUID.randomUUID(), school, staff, staff);
        asApplication();
        assign(overdue, paid);
        // The first instalment of the second student is paid; the other one is charged but not due yet.
        payInstallment(paid, 1);
        assertThat(balance(paid)).as("a ledger balance is still open").isNotEqualTo("0.00");
        exams.generateHallTickets(tenant, user, cycle);
        String reason = "SELECT ineligible_reason FROM app.hall_ticket WHERE student_profile_id=?";
        assertThat(jdbc.queryForObject(reason, String.class, overdue.profile())).isEqualTo("FEE_DUES");
        assertThat(jdbc.queryForObject(reason, String.class, paid.profile())).isEqualTo("ELIGIBLE");
        assertThat(jdbc.queryForObject(reason, String.class, noAccount.profile())).isEqualTo("FEE_BALANCE_UNAVAILABLE");
        assertThat(exams.generateHallTickets(tenant, user, cycle)).containsEntry("generated", 0);
    }

    @Test
    void withoutALibraryFeeItemTheReturnWorksAndTheLibraryKeepsTheFine() {
        approvedFees(today.plusDays(20));
        Student assigned = student(), noAccount = student();
        asApplication();
        assign(assigned);
        assertThat(returnLateBook(assigned)).containsEntry("feePostingStatus", "KEPT_IN_LIBRARY")
                .extracting("message").asString().contains("no fee item of the type Library");
        assertThat(returnLateBook(noAccount)).extracting("message").asString().contains("no fee account yet");
        assertThat(balance(assigned)).isEqualTo("300.00");
        assertThat(campus.payFine(tenant, user, school, fineOf(assigned))).containsEntry("status", "PAID");

        // The same fine can be waived without any fee setup.
        approveWaiver(fineOf(noAccount));
    }

    @Test
    void theSchoolsLibraryFeeItemIsUsedWhenTheLiveFeesDoNotHaveOne() {
        approvedFees(today.plusDays(20));
        UUID library = head("Library fine", "LIBRARY");
        Student student = student(), closed = student();
        asApplication();
        assign(student, closed);
        assertThat(returnLateBook(student)).containsEntry("feePostingStatus", "POSTED");
        assertThat(balance(student)).isEqualTo("350.00");
        assertThat(jdbc.queryForObject("SELECT fee_head_id FROM app.ledger_entry WHERE narrative='Library fine charge'", UUID.class)).isEqualTo(library);
        assertThat(reads.listInstitutionInvoices(tenant, user, school, ""))
                .filteredOn(row -> Boolean.TRUE.equals(row.get("libraryFine"))).singleElement()
                .extracting(row -> row.get("installmentNumber")).isEqualTo(3);

        payInstallment(student, 3);
        assertThat(jdbc.queryForObject("SELECT status FROM app.library_fine WHERE id=?", String.class, fineOf(student))).isEqualTo("PAID");
        assertThat(balance(student)).isEqualTo("300.00");

        jdbc.update("UPDATE app.student_fee_account SET status='CLOSED' WHERE student_profile_id=?", closed.profile());
        assertThat(returnLateBook(closed)).extracting("message").asString().contains("fee account is closed");
        asOwner();
        lockThisMonth();
        asApplication();
        assertThat(returnLateBook(student)).extracting("message").asString().contains("accounts are locked");
    }

    @Test
    void anApprovedWaiverTakesTheFineOffTheFeeAccount() {
        approvedFees(today.plusDays(20));
        head("Library fine", "LIBRARY");
        Student student = student();
        asApplication();
        assign(student);
        returnLateBook(student);
        UUID fine = fineOf(student);
        approveWaiver(fine);
        assertThat(balance(student)).isEqualTo("300.00");
        assertThat(port.linkedInstallments(tenant, "LIBRARY_FINE", List.of(fine)).get(fine).status()).isEqualTo("CANCELLED");
        assertThatThrownBy(() -> fees.postReversalCredit(tenant, "LIBRARY_FINE", fine, UUID.randomUUID(), approver))
                .isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("already has a different reversal");
        assertThat(count("FROM app.ledger_entry WHERE entry_type='REVERSAL'")).isEqualTo(1);
    }

    @Test
    void aDiscountOfAWholeLibraryFineClearsTheFineInTheLibraryToo() {
        approvedFees(today.plusDays(20));
        UUID library = head("Library fine", "LIBRARY");
        Student student = student();
        asApplication();
        assign(student);
        returnLateBook(student);
        UUID fine = fineOf(student), discount = UUID.randomUUID();
        asOwner();
        jdbc.update("""
            INSERT INTO app.concession(tenant_id,concession_id,institution_id,student_fee_account_id,student_installment_id,fee_head_id,amount,reason,requested_by,approval_request_id,status,created_by,updated_by)
            SELECT si.tenant_id,?,si.institution_id,si.student_fee_account_id,si.student_installment_id,?,50,'Help',?,?,'REQUESTED',?,?
              FROM app.student_installment si JOIN app.student_fee_account a USING (tenant_id,student_fee_account_id)
             WHERE a.student_profile_id=? AND si.installment_no=3
            """, discount, library, staff, approval("CONCESSION", discount), staff, staff, student.profile());
        asApplication();
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        new ConcessionApprovalOutcomeHandler(named, mock(AuditLogService.class), new FeeCredits(named, new LibraryFineSettlement(jdbc, port)))
                .apply(tenant, ApprovalRequest.builder().id(new ApprovalRequestId(tenant, UUID.randomUUID()))
                        .processCode("CONCESSION").subjectType("CONCESSION").subjectId(discount).build(), true, approver);
        assertThat(balance(student)).isEqualTo("300.00");
        assertThat(jdbc.queryForObject("SELECT status FROM app.library_fine WHERE id=?", String.class, fine)).isEqualTo("PAID");
        assertThatThrownBy(() -> fees.postReversalCredit(tenant, "LIBRARY_FINE", fine, UUID.randomUUID(), approver))
                .as("the amount is not taken off twice").isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void cancellingATransportSeatTakesTheChargeOffTheFeeAccount() {
        approvedFees(today.plusDays(20));
        Student student = student();
        UUID route = UUID.randomUUID(), stop = UUID.randomUUID();
        jdbc.update("INSERT INTO app.transport_route(id,tenant_id,institution_id,route_name,vehicle_number,driver_name,total_capacity) VALUES (?,?,?,'Route 1','KA01','Driver',10)",
                route, tenant, school);
        jdbc.update("INSERT INTO app.route_stop(id,tenant_id,institution_id,route_id,stop_name,fee_amount,stop_order,fee_structure_reference) VALUES (?,?,?,?,'Stop 1',75,1,'TRANSPORT')",
                stop, tenant, school, route);
        asApplication();
        assign(student);
        Map<String, Object> seat = campus.allocateTransport(tenant, user,
                new TransportController.AllocationRequest(school, route, stop, null, stop, stop, student.profile()));
        assertThat(seat).containsEntry("feePostingStatus", "POSTED");
        assertThat(balance(student)).isEqualTo("375.00");
        assertThat(campus.cancelTransportAllocation(tenant, user, school, (UUID) seat.get("allocationId")))
                .containsEntry("feeCreditStatus", "POSTED");
        assertThat(balance(student)).isEqualTo("300.00");
    }

    private void approveWaiver(UUID fine) {
        // The real request of the library, as the application: before SQL 171 it was refused by a foreign key (NB-12).
        com.edu360.api.tenant.TenantContext.set(tenant, null, null, "LIST", java.util.Set.of(school), "SCHOOL_ACCOUNTANT", null);
        UUID approval;
        try {
            approval = (UUID) campus.requestLibraryFineWaiver(tenant, user, school, fine, "The library was closed").get("approvalRequestId");
        } finally {
            com.edu360.api.tenant.TenantContext.clear();
        }
        assertThat(jdbc.queryForObject("SELECT approver_role_code FROM app.approval_step WHERE approval_request_id=?", String.class, approval)).isEqualTo("MANAGEMENT");
        UUID waiver = jdbc.queryForObject("SELECT id FROM app.library_fine_waiver WHERE approval_request_id=?", UUID.class, approval);
        ApprovalRequest request = ApprovalRequest.builder().id(new ApprovalRequestId(tenant, approval)).institutionId(school)
                .processCode("LIBRARY_FINE_WAIVER").subjectType("LIBRARY_FINE_WAIVER").subjectId(waiver).build();
        new LibraryFineWaiverApprovalOutcomeHandler(jdbc, mock(AuditLogService.class), port).apply(tenant, request, true, approver);
        assertThat(jdbc.queryForObject("SELECT status FROM app.library_fine_waiver WHERE id=?", String.class, waiver)).isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("SELECT amount-amount_paid-waived_amount FROM app.library_fine WHERE id=?", BigDecimal.class, fine)).isEqualByComparingTo("0");
    }
}
