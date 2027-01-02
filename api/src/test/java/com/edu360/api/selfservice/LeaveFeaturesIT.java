package com.edu360.api.selfservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalRouting;
import com.edu360.api.approval.ApprovalScopeResolver;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.approval.DelegationRepository;
import com.edu360.api.approval.dto.DecideApprovalRequestDto;
import com.edu360.api.attendance.AcademicCalendarReadAdapter;
import com.edu360.api.attendance.C2BellScheduleReadAdapter;
import com.edu360.api.attendance.C5ApprovedStaffLeaveReadAdapter;
import com.edu360.api.attendance.JdbcPayrollAttendanceReadAdapter;
import com.edu360.api.attendance.StaffAttendancePolicyService;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.SelfApprovalForbiddenException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.files.FileContentInspector;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.FileScanner;
import com.edu360.api.files.FileService;
import com.edu360.api.files.JdbcFileAccessPolicy;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.identity.UserType;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.institution.LeaveApproverSettingRepository;
import com.edu360.api.institution.StaffAssignmentRepository;
import com.edu360.api.institution.StaffProfileRepository;
import com.edu360.api.payroll.InstitutionWorkingDayReadAdapter;
import com.edu360.api.payroll.PayrollCalculationService;
import com.edu360.api.payroll.PayrollLeaveReadPort;
import com.edu360.api.payroll.PayrollOrchestrationService;
import com.edu360.api.payroll.PayrollOwnerAccessGuard;
import com.edu360.api.payroll.PayrollPayslipService;
import com.edu360.api.payroll.PayrollSensitiveAccessAudit;
import com.edu360.api.payroll.PayslipPdfRenderer;
import com.edu360.api.payroll.PayrollRunApprovalOutcomeHandler;
import com.edu360.api.payroll.PayrollWorkflowService;
import com.edu360.api.academic.PromotionRunRepository;
import com.edu360.api.academic.service.SubstituteService;
import com.edu360.api.rbac.ActionCatalogRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RoleActionRepository;
import com.edu360.api.rbac.RoleDefinitionRepository;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.TenantHandoverService;
import com.edu360.api.rbac.UserRoleAssignmentRepository;
import com.edu360.api.rolldown.RoleRolldownDefaultRepository;
import com.edu360.api.rolldown.RoleRolldownOverrideRepository;
import com.edu360.api.selfservice.dto.LeaveRequestCreateRequest;
import com.edu360.api.selfservice.dto.LeaveRequestResponse;
import com.edu360.api.guardian.StudentGuardianLinkRepository;
import com.edu360.api.student.TeacherSectionAccess;
import com.edu360.api.studentleave.StudentLeaveApprovalOutcomeHandler;
import com.edu360.api.studentleave.StudentLeaveListService;
import com.edu360.api.studentleave.StudentLeavePaperAccess;
import com.edu360.api.studentleave.StudentLeaveService;
import com.edu360.api.studentleave.dto.StudentLeaveCreateRequest;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;
import jakarta.persistence.EntityManager;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Batch 3 leave features on a real Postgres: HR confirms unpaid days and payroll waits (UD-52), off days between two
 * leave days (UD-53) and their pay (UD-59), the student leave list and its medical papers (UD-54), and cancelling with a reason.
 *
 * The approval engine, the JPA repositories, the permission check and the role grants are the real ones. The data is
 * written by the login user; every service call runs as edu_app with row security on. One transaction, rolled back.
 * Run: set EDU360_T10_JDBC_URL, _USER and _PASSWORD (a superuser of a database with all migrations, also 85 to 89),
 * then mvnw -Dtest=LeaveFeaturesIT test
 */
@EnabledIfEnvironmentVariable(named = "EDU360_T10_JDBC_URL", matches = ".+")
class LeaveFeaturesIT {
    private final UUID tenant = UUID.randomUUID(), office = UUID.randomUUID();
    private final UUID college = UUID.randomUUID(), other = UUID.randomUUID();
    private final LocalDate today = LocalDate.now();
    private final AuditLogService audit = mock(AuditLogService.class);
    private final InAppNotifier notifier = mock(InAppNotifier.class);
    private final LocalFileStorage storage = mock(LocalFileStorage.class);
    private Connection connection;
    private JdbcTemplate jdbc;
    private EntityManager em;
    private LocalContainerEntityManagerFactoryBean factoryBean;
    private ApprovalInboxService inbox;
    private StaffLeaveService leave;
    private StaffLeaveCancelService cancels;
    private UnpaidLeaveService unpaid;
    private SubstituteService substitutes;
    private PayrollWorkflowService payroll;
    private PayrollOwnerAccessGuard payrollAccess;
    private PayrollOrchestrationService orchestration;
    private StudentLeaveService studentLeave;
    private StudentLeaveListService studentList;
    private FileService files;
    private boolean school;
    private UUID physics, arts, section, otherSection, offering, year, casual, lossOfPay;
    private int number;

    private record Actor(UUID user, TenantPrincipal principal, String role, UUID assignment, ScopeType scope,
            UUID institution, UUID profile, UUID staffAssignment) {}
    private record Pupil(UUID enrollment, Actor parent) {}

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
        StaffProfileRepository profiles = repositories.getRepository(StaffProfileRepository.class);
        StaffAssignmentRepository assignments = repositories.getRepository(StaffAssignmentRepository.class);
        LeaveApproverSettingRepository approvers = repositories.getRepository(LeaveApproverSettingRepository.class);
        PermissionEvaluatorService permissions = new PermissionEvaluatorService(repositories.getRepository(ActionCatalogRepository.class),
                held, repositories.getRepository(RoleActionRepository.class), roles, null);
        ApprovalRouting routing = new ApprovalRouting(repositories.getRepository(DelegationRepository.class), permissions, roles, held,
                repositories.getRepository(RoleRolldownOverrideRepository.class),
                repositories.getRepository(RoleRolldownDefaultRepository.class), institutions);
        ApprovalScopeResolver scopes = new ApprovalScopeResolver(permissions, profiles, assignments);
        scopes.setDataSource(source);
        inbox = new ApprovalInboxService(requests, steps, audit, repositories.getRepository(StudentGuardianLinkRepository.class),
                institutions, repositories.getRepository(PromotionRunRepository.class), permissions, routing, approvers, scopes);
        inbox.setDataSource(source);
        StudentLeavePaperAccess papers = new StudentLeavePaperAccess(jdbc, permissions, requests, steps, inbox);
        ReflectionTestUtils.setField(inbox, "studentLeavePapers", papers);

        unpaid = new UnpaidLeaveService(jdbc, permissions, audit);
        unpaid.setInAppNotifier(notifier);
        StaffLeaveApprovalOutcomeHandler staffHandler = new StaffLeaveApprovalOutcomeHandler(jdbc);
        staffHandler.setUnpaidLeaveService(unpaid);
        inbox.setOutcomeHandlers(List.of(staffHandler, new StudentLeaveApprovalOutcomeHandler(jdbc), new PayrollRunApprovalOutcomeHandler(jdbc)));
        leave = new StaffLeaveService(jdbc, permissions, profiles, assignments, institutions, approvers, requests, steps, audit);
        cancels = new StaffLeaveCancelService(jdbc, permissions, requests, steps, inbox, audit);
        cancels.setInAppNotifier(notifier);
        substitutes = mock(SubstituteService.class);
        cancels.setSubstituteService(substitutes);
        payrollAccess = new PayrollOwnerAccessGuard(permissions, mock(TenantHandoverService.class));
        payroll = new PayrollWorkflowService(jdbc, payrollAccess, audit);
        StaffLeaveReadService leaveReads = new StaffLeaveReadService(jdbc);
        orchestration = new PayrollOrchestrationService(jdbc, payrollAccess, new JdbcPayrollAttendanceReadAdapter(jdbc), new PayrollLeaveReadPort(leaveReads),
                new InstitutionWorkingDayReadAdapter(new StaffAttendancePolicyService(jdbc, new C2BellScheduleReadAdapter(jdbc),
                        new AcademicCalendarReadAdapter(jdbc), new C5ApprovedStaffLeaveReadAdapter(leaveReads, profiles))),
                new PayrollCalculationService(), new PayrollSensitiveAccessAudit(jdbc));
        studentLeave = new StudentLeaveService(jdbc, permissions, requests, steps);
        studentList = new StudentLeaveListService(jdbc, permissions, new TeacherSectionAccess(jdbc), papers);
        JdbcFileAccessPolicy policy = new JdbcFileAccessPolicy(jdbc);
        ReflectionTestUtils.setField(policy, "permissions", permissions);
        ReflectionTestUtils.setField(policy, "studentLeavePapers", papers);
        ReflectionTestUtils.setField(policy, "approvalRouting", routing);
        ReflectionTestUtils.setField(policy, "approvalRequests", requests);
        ReflectionTestUtils.setField(policy, "approvalSteps", steps);
        ReflectionTestUtils.setField(policy, "approvalScopeResolver", scopes);
        when(storage.openRead(anyString())).thenAnswer(c -> new ByteArrayInputStream(new byte[] {1}));
        files = new FileService(repositories.getRepository(FileObjectRepository.class), storage, permissions,
                mock(FileContentInspector.class), mock(FileScanner.class), policy, audit, false);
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

    // ---------------------------------------------------------------- unpaid leave and payroll (UD-52)

    @Test
    void approvalNeverWaitsForHrAndPayrollWaitsUntilHrConfirms() {
        seed(false);
        Actor clerk = staff("OFFICE_STAFF", null), hr = staff("HR_MANAGER", null), principal = staff("PRINCIPAL_COLLEGE", null);
        Actor officer = staff("PAYROLL_OFFICER", null), admin = staff("COLLEGE_ADMIN", null);
        balance(clerk, "1");
        LocalDate monday = mondayLastMonth();
        UUID run = payrollRun(officer, clerk, monday.withDayOfMonth(1), "DRAFT");
        asApplication();

        // Three days with one day left: one paid, two unpaid.
        UUID id = as(clerk, () -> submit(clerk, casual, monday, monday.plusDays(2)));
        approve(id, hr, principal);
        assertThat(row(id)).containsEntry("status", "APPROVED").containsEntry("loss_of_pay_confirm_required", true)
                .containsEntry("loss_of_pay_confirmed_by", null);
        assertThat(used(clerk)).isEqualByComparingTo("1");
        verify(notifier).notify(eq(tenant), eq(hr.user()), eq(college), eq("UNPAID_LEAVE_TO_CONFIRM"), anyString(), anyString(),
                eq("UNPAID_LEAVE"), eq(id), any(), any(), anyString());
        verify(notifier, never()).notify(eq(tenant), eq(admin.user()), any(), eq("UNPAID_LEAVE_TO_CONFIRM"), any(), any(), any(), any(), any(), any(), any());

        assertThatThrownBy(() -> as(officer, () -> payroll.submit(tenant, officer.principal(), college, run)))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class, e -> assertThat(e.getErrorCode()).isEqualTo("PAYROLL_UNPAID_LEAVE_NOT_CONFIRMED"))
                .hasMessageContaining("1 leave in ").hasMessageContaining("(2 in total)");

        denied(() -> as(clerk, () -> unpaid.waiting(tenant, clerk.user(), null)));
        assertThat(as(hr, () -> unpaid.waiting(tenant, hr.user(), null))).singleElement().satisfies(item -> {
            assertThat(item.unpaidDays()).isEqualByComparingTo("2");
            assertThat(item.canConfirm()).isTrue();
        });
        // The College Admin sees what holds the payroll up, but HR confirms it.
        assertThat(as(admin, () -> unpaid.waiting(tenant, admin.user(), college))).singleElement()
                .satisfies(item -> assertThat(item.canConfirm()).isFalse());
        for (Actor wrong : List.of(admin, principal, clerk, officer)) denied(() -> confirm(wrong, id));
        confirm(hr, id);
        assertThat(row(id)).containsEntry("loss_of_pay_confirmed_by", hr.user()).containsEntry("status", "APPROVED");
        assertThat(used(clerk)).isEqualByComparingTo("1");
        assertThat(as(hr, () -> unpaid.waiting(tenant, hr.user(), null))).isEmpty();
        refused("LOSS_OF_PAY_ALREADY_CONFIRMED", () -> confirm(hr, id));
        assertThat(as(officer, () -> payroll.submit(tenant, officer.principal(), college, run)).status()).isEqualTo("SUBMITTED");

        // A second unpaid leave approved while the payroll waits stops the approval, not the way back.
        UUID late = as(clerk, () -> submit(clerk, lossOfPay, monday.plusDays(3), monday.plusDays(3)));
        approve(late, hr, principal);
        UUID payrollRequest = runRequest(run);
        refused("PAYROLL_UNPAID_LEAVE_NOT_CONFIRMED", () -> decide(principal, payrollRequest, 1, "APPROVED", null));
        assertThat(runStatus(run)).isEqualTo("SUBMITTED");
        decide(principal, payrollRequest, 1, "REJECTED", "Unpaid leave is open");
        assertThat(runStatus(run)).isEqualTo("DRAFT");
        confirm(hr, late);
        as(officer, () -> payroll.submit(tenant, officer.principal(), college, run));
        decide(principal, runRequest(run), 1, "APPROVED", null);
        assertThat(runStatus(run)).isEqualTo("APPROVED");

        refused("LEAVE_PAYROLL_APPROVED", () -> cancelFinal(principal, id));
        assertThat(used(clerk)).isEqualByComparingTo("1");
    }

    @Test
    void olderApprovedLeaveNeverStopsAPayrollAndIsNotListed() {
        seed(false);
        Actor clerk = staff("OFFICE_STAFF", null), hr = staff("HR_MANAGER", null), officer = staff("PAYROLL_OFFICER", null);
        LocalDate monday = mondayLastMonth();
        UUID old = approvedLeave(clerk, monday, monday.plusDays(1), "2", false);
        UUID run = payrollRun(officer, clerk, monday.withDayOfMonth(1), "DRAFT");
        asApplication();
        assertThat(as(hr, () -> unpaid.waiting(tenant, hr.user(), null))).isEmpty();
        refused("LOSS_OF_PAY_NOT_REQUIRED", () -> confirm(hr, old));
        assertThat(as(officer, () -> payroll.submit(tenant, officer.principal(), college, run)).status()).isEqualTo("SUBMITTED");
        assertThat(row(old)).containsEntry("loss_of_pay_confirmed_by", null);
    }

    @Test
    void someoneElseConfirmsWhenTheOnlyHolderIsOnLeave() {
        seed(false);
        Actor hr = staff("HR_MANAGER", null), admin = staff("COLLEGE_ADMIN", null), clerk = staff("OFFICE_STAFF", null);
        Actor stranger = person("COLLEGE_ADMIN", UserType.STAFF, ScopeType.INSTITUTION, other, null);
        LocalDate monday = mondayLastMonth();
        UUID first = approvedLeave(hr, monday, monday, "1", true), second = approvedLeave(hr, monday.plusDays(1), monday.plusDays(1), "1", true);
        asApplication();
        denied(() -> confirm(hr, first));
        denied(() -> confirm(clerk, first));
        assertThatThrownBy(() -> confirm(stranger, first)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(as(admin, () -> unpaid.waiting(tenant, admin.user(), null))).hasSize(2).allMatch(UnpaidLeaveService.UnpaidLeave::canConfirm);
        confirm(admin, first);
        asOwner();
        Actor secondHr = staff("HR_MANAGER", null);
        asApplication();
        denied(() -> confirm(admin, second));
        confirm(secondHr, second);
    }

    @Test
    void theSchoolAdminConfirmsInASchool() {
        seed(true);
        Actor clerk = staff("SCHOOL_OFFICE_STAFF", null), principal = staff("SCHOOL_PRINCIPAL", null);
        Actor admin = person("SCHOOL_ADMIN", UserType.STAFF, ScopeType.TENANT, null, null);
        LocalDate monday = mondayLastMonth();
        asApplication();
        UUID id = as(clerk, () -> submit(clerk, lossOfPay, monday, monday));
        approve(id, principal);
        denied(() -> confirm(principal, id));
        confirm(admin, id);
        assertThat(row(id)).containsEntry("loss_of_pay_confirmed_by", admin.user());
    }

    // ---------------------------------------------------------------- off days (UD-53, NB-21)

    @Test
    void theOffDayRuleCountsTheDaysInBetweenForNewRequestsOnly() {
        seed(false);
        Actor clerk = staff("OFFICE_STAFF", null);
        balance(clerk, "20");
        LocalDate friday = today.plusDays(14).with(TemporalAdjusters.next(DayOfWeek.FRIDAY));
        asApplication();
        UUID before = as(clerk, () -> submit(clerk, casual, friday, friday.plusDays(3)));
        assertThat((BigDecimal) row(before).get("days_counted")).isEqualByComparingTo("2");
        as(clerk, () -> jdbc.update("INSERT INTO app.staff_leave_rule(tenant_id,institution_id,count_days_between,created_by,updated_by) VALUES (?,?,true,?,?)", tenant, college, office, office));
        assertThat((BigDecimal) row(before).get("days_counted")).isEqualByComparingTo("2");
        UUID after = as(clerk, () -> submit(clerk, casual, friday.plusWeeks(1), friday.plusWeeks(1).plusDays(3)));
        assertThat((BigDecimal) row(after).get("days_counted")).isEqualByComparingTo("4");
        UUID edge = as(clerk, () -> submit(clerk, casual, friday.plusWeeks(2), friday.plusWeeks(2).plusDays(2)));
        assertThat((BigDecimal) row(edge).get("days_counted")).isEqualByComparingTo("1");
    }

    @Test
    void theInstitutionsOwnWeeklyOffDaysAreUsed() {
        seed(false);
        insert("weekly_off_rule", "weekly_off_rule_id", "institution_id,day_of_week,occurrence,day_type,effective_from", college, 7, "ALL", "OFF", today.minusYears(1));
        Actor clerk = staff("OFFICE_STAFF", null);
        balance(clerk, "20");
        LocalDate friday = today.plusDays(14).with(TemporalAdjusters.next(DayOfWeek.FRIDAY));
        asApplication();
        UUID id = as(clerk, () -> submit(clerk, casual, friday, friday.plusDays(3)));
        assertThat((BigDecimal) row(id).get("days_counted")).isEqualByComparingTo("3");
    }

    // ---------------------------------------------------------------- off days and pay (UD-59)

    /** One payroll for the last month, basic pay 1,000 for each working day, so a lost day is always 1,000. */
    @Test
    void payrollCutsTheOffDaysThatTheRuleCountedInUnpaidLeave() {
        seed(false);
        payrollCalendar("{6,7}");
        Actor hr = staff("HR_MANAGER", null), principal = staff("PRINCIPAL_COLLEGE", null), officer = staff("PAYROLL_OFFICER", null);
        Actor unpaidStaff = staff("OFFICE_STAFF", null), older = staff("OFFICE_STAFF", null), partPaid = staff("OFFICE_STAFF", null);
        Actor paid = staff("OFFICE_STAFF", null), both = staff("OFFICE_STAFF", null), cancelled = staff("OFFICE_STAFF", null);
        Actor halfDay = staff("OFFICE_STAFF", null), leaver = staff("OFFICE_STAFF", null), wholeMonth = staff("OFFICE_STAFF", null);
        Actor afterSwitchOff = staff("OFFICE_STAFF", null);
        balance(partPaid, "1");
        balance(paid, "10");
        balance(both, "10");
        LocalDate friday = mondayLastMonth().plusDays(4), monday = friday.plusDays(3);
        YearMonth month = YearMonth.from(friday);
        LocalDate first = month.atDay(1), last = month.atEndOfMonth();
        int working = (int) first.datesUntil(last.plusDays(1)).filter(day -> day.getDayOfWeek().getValue() < 6).count();
        for (Actor who : List.of(unpaidStaff, older, partPaid, paid, cancelled, leaver, afterSwitchOff)) salaryAndWork(who, month, working, friday, monday);
        salaryAndWork(both, month, working, friday, monday.plusDays(2));
        salaryAndWork(halfDay, month, working, friday, friday);
        salaryAndWork(wholeMonth, month, working, first, last);
        // Left on the Sunday of the leave: the Friday is lost, the off days are not between two of their work days.
        jdbc.update("UPDATE app.staff_profile SET left_on=? WHERE tenant_id=? AND staff_profile_id=?", friday.plusDays(2), tenant, leaver.profile());
        jdbc.update("DELETE FROM app.staff_daily_attendance WHERE tenant_id=? AND staff_user_id=? AND attendance_date>?", tenant, leaver.user(), friday);
        jdbc.update("UPDATE app.staff_leave_policy SET half_day_allowed=true WHERE tenant_id=?", tenant);
        asApplication();

        UUID oldLeave = as(older, () -> submit(older, lossOfPay, friday, monday));
        offDayRule(hr, true);
        UUID newLeave = as(unpaidStaff, () -> submit(unpaidStaff, lossOfPay, friday, monday));
        UUID partLeave = as(partPaid, () -> submit(partPaid, casual, friday, monday));
        UUID paidLeave = as(paid, () -> submit(paid, casual, friday, monday));
        UUID bothUnpaid = as(both, () -> submit(both, lossOfPay, friday, monday));
        UUID bothPaid = as(both, () -> submit(both, casual, monday.plusDays(1), monday.plusDays(2)));
        UUID cancelledLeave = as(cancelled, () -> submit(cancelled, lossOfPay, friday, monday));
        UUID leaverLeave = as(leaver, () -> submit(leaver, lossOfPay, friday, monday));
        UUID monthLeave = as(wholeMonth, () -> submit(wholeMonth, lossOfPay, first, last));
        UUID half = as(halfDay, () -> leave.submit(tenant, halfDay.principal(), new LeaveRequestCreateRequest(
                lossOfPay, friday, friday, "HALF_DAY", "FIRST_HALF", "Family work", null, null))).leaveRequestId();
        offDayRule(hr, false);
        UUID offLeave = as(afterSwitchOff, () -> submit(afterSwitchOff, lossOfPay, friday, monday));
        for (UUID id : List.of(oldLeave, newLeave, partLeave, paidLeave, bothUnpaid, bothPaid, cancelledLeave, leaverLeave, monthLeave, half, offLeave)) {
            approve(id, hr, principal);
        }
        assertThat(offDaysOf(newLeave)).containsExactly(friday.plusDays(1), friday.plusDays(2));
        for (UUID none : List.of(oldLeave, bothPaid, half, offLeave)) assertThat(offDaysOf(none)).isEmpty();
        assertThat((BigDecimal) row(partLeave).get("loss_of_pay_days")).isEqualByComparingTo("3");
        cancelFinal(principal, cancelledLeave);

        PayrollOrchestrationService.PayrollRunPreview run = as(officer, () -> orchestration.createDraft(tenant, officer.principal(), college, month));
        pay(run, unpaidStaff, "4", "2", "0", working - 4);
        pay(run, older, "2", "0", "0", working - 2);
        pay(run, afterSwitchOff, "2", "0", "0", working - 2);
        pay(run, partPaid, "3", "1", "0", working - 3);
        pay(run, paid, "0", "0", "2", working);
        pay(run, both, "4", "2", "2", working - 4);
        pay(run, cancelled, "2", "0", "0", working - 2); // no leave any more, and absent on the two working days
        pay(run, wholeMonth, String.valueOf(working), "0", "0", 0);
        PayrollOrchestrationService.PayrollStaffLine left = line(run, leaver);
        assertThat(left.unpaidOffDays()).isZero();
        assertThat(left.lossOfPayDays()).isEqualByComparingTo("1");
        PayrollOrchestrationService.PayrollStaffLine halfLine = line(run, halfDay);
        assertThat(halfLine.lossOfPayDays()).isEqualByComparingTo("0.5");
        assertThat(halfLine.unpaidOffDays()).isZero();

        assertThat(line(run, unpaidStaff).plainBreakdown())
                .contains("paid time: " + (working - 4) + " days (present days, half-days counted as half, and approved paid leave, less 2 off days between unpaid leave days)")
                .contains("loss of pay: 4 days (2 off days included) at ").contains(" per working day = ");
        assertThat(line(run, older).plainBreakdown()).doesNotContain("off day").contains("loss of pay: 2 days at ");
        assertThat(line(run, partPaid).plainBreakdown()).contains("(1 off day included)");

        // HR still has to confirm; the gate names the same days that payroll cuts.
        refused("PAYROLL_UNPAID_LEAVE_NOT_CONFIRMED", () -> as(officer, () -> payroll.submit(tenant, officer.principal(), college, run.payrollRunId())));
        // Opening it again, after the switch changed, gives the same sums.
        PayrollOrchestrationService.PayrollRunPreview again = as(officer, () -> orchestration.createDraft(tenant, officer.principal(), college, month));
        assertThat(again.netTotal()).isEqualByComparingTo(run.netTotal());

        asOwner();
        assertThat(payslipOf(run.payrollRunId(), officer, unpaidStaff).unpaidOffDays()).isEqualByComparingTo("2");
    }

    @Test
    void aLeaveOverTwoMonthsLosesEachOffDayInItsOwnMonth() {
        seed(false);
        payrollCalendar("{6,7}");
        Actor hr = staff("HR_MANAGER", null), principal = staff("PRINCIPAL_COLLEGE", null), officer = staff("PAYROLL_OFFICER", null), clerk = staff("OFFICE_STAFF", null);
        YearMonth second = YearMonth.from(today).minusMonths(1), firstMonth = second.minusMonths(1);
        // From a Wednesday to a Wednesday around the turn of the month, with a holiday on the first day of the second month.
        LocalDate from = second.atDay(1).minusDays(7).with(TemporalAdjusters.previousOrSame(DayOfWeek.WEDNESDAY));
        LocalDate to = second.atDay(1).plusDays(7).with(TemporalAdjusters.nextOrSame(DayOfWeek.WEDNESDAY));
        insert("academic_calendar_event", "academic_calendar_event_id", "academic_session_id,institution_id,source_level,event_type,title,start_date,end_date",
                year, college, "INSTITUTION", "LOCAL_HOLIDAY", "Founders day", second.atDay(1), second.atDay(1));
        for (YearMonth month : List.of(firstMonth, second)) attendance(clerk, month, from, to);
        salary(clerk, firstMonth.atDay(1), "22000");
        asApplication();
        offDayRule(hr, true);
        UUID id = as(clerk, () -> submit(clerk, lossOfPay, from, to));
        approve(id, hr, principal);
        long inFirst = from.datesUntil(second.atDay(1)).count(), inSecond = second.atDay(1).datesUntil(to.plusDays(1)).count();
        assertThat((BigDecimal) row(id).get("loss_of_pay_days")).isEqualByComparingTo(BigDecimal.valueOf(inFirst + inSecond));
        assertThat(offDaysOf(id)).contains(second.atDay(1));

        BigDecimal one = line(as(officer, () -> orchestration.createDraft(tenant, officer.principal(), college, firstMonth)), clerk).lossOfPayDays();
        BigDecimal two = line(as(officer, () -> orchestration.createDraft(tenant, officer.principal(), college, second)), clerk).lossOfPayDays();
        // Every date of the leave costs one day, in the month of its own date.
        assertThat(one).isEqualByComparingTo(BigDecimal.valueOf(inFirst));
        assertThat(two).isEqualByComparingTo(BigDecimal.valueOf(inSecond));
    }

    @Test
    void aSaturdayThatOnlyPayrollWorksIsCutOnce() {
        seed(false);
        payrollCalendar("{7}");
        Actor hr = staff("HR_MANAGER", null), principal = staff("PRINCIPAL_COLLEGE", null), officer = staff("PAYROLL_OFFICER", null), clerk = staff("OFFICE_STAFF", null);
        LocalDate friday = mondayLastMonth().plusDays(4), monday = friday.plusDays(3);
        YearMonth month = YearMonth.from(friday);
        int working = (int) month.atDay(1).datesUntil(month.plusMonths(1).atDay(1)).filter(day -> day.getDayOfWeek() != DayOfWeek.SUNDAY).count();
        salaryAndWork(clerk, month, working, friday, monday);
        asApplication();
        offDayRule(hr, true);
        UUID id = as(clerk, () -> submit(clerk, lossOfPay, friday, monday));
        approve(id, hr, principal);
        assertThat(offDaysOf(id)).hasSize(2);
        pay(as(officer, () -> orchestration.createDraft(tenant, officer.principal(), college, month)), clerk, "4", "1", "0", working - 4);
    }

    private void offDayRule(Actor by, boolean on) {
        as(by, () -> jdbc.update("""
                INSERT INTO app.staff_leave_rule(tenant_id,institution_id,count_days_between,created_by,updated_by) VALUES (?,?,?,?,?)
                ON CONFLICT (tenant_id,institution_id) DO UPDATE SET count_days_between=EXCLUDED.count_days_between
                """, tenant, college, on, office, office));
    }

    private List<LocalDate> offDaysOf(UUID leaveId) {
        return jdbc.queryForList("SELECT unnest(off_days_between) FROM app.leave_request WHERE tenant_id=? AND leave_request_id=? ORDER BY 1",
                java.sql.Date.class, tenant, leaveId).stream().map(java.sql.Date::toLocalDate).toList();
    }

    private static PayrollOrchestrationService.PayrollStaffLine line(PayrollOrchestrationService.PayrollRunPreview run, Actor who) {
        return run.lines().stream().filter(item -> item.staffProfileId().equals(who.profile())).findFirst().orElseThrow();
    }

    private static void pay(PayrollOrchestrationService.PayrollRunPreview run, Actor who, String lostDays, String offDays, String paidLeave, int paidDays) {
        PayrollOrchestrationService.PayrollStaffLine line = line(run, who);
        assertThat(line.lossOfPayDays()).isEqualByComparingTo(lostDays);
        assertThat(line.unpaidOffDays()).isEqualByComparingTo(offDays);
        assertThat(line.paidLeaveDays()).isEqualByComparingTo(paidLeave);
        assertThat(line.lossOfPay()).isEqualByComparingTo(new BigDecimal(lostDays).multiply(new BigDecimal("1000")));
        assertThat(line.net()).isEqualByComparingTo(BigDecimal.valueOf(paidDays * 1000L));
    }

    /** What the payslip of a locked month gets. The approval steps before the lock are tested elsewhere. */
    private PayslipPdfRenderer.PayslipData payslipOf(UUID run, Actor officer, Actor who) {
        jdbc.execute("SET LOCAL session_replication_role = replica");
        jdbc.update("UPDATE app.payroll_run SET status='LOCKED' WHERE tenant_id=? AND payroll_run_id=?", tenant, run);
        PayslipPdfRenderer renderer = mock(PayslipPdfRenderer.class);
        when(renderer.render(any())).thenReturn(new byte[] {1});
        FileService stored = mock(FileService.class);
        when(stored.upload(any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            com.edu360.api.files.FileUploadResponse response = mock(com.edu360.api.files.FileUploadResponse.class);
            when(response.fileId()).thenReturn(UUID.randomUUID());
            return response;
        });
        as(officer, () -> new PayrollPayslipService(jdbc, payrollAccess, renderer, stored).generate(tenant, officer.principal(), college, run));
        jdbc.execute("SET LOCAL session_replication_role = origin");
        org.mockito.ArgumentCaptor<PayslipPdfRenderer.PayslipData> data = org.mockito.ArgumentCaptor.forClass(PayslipPdfRenderer.PayslipData.class);
        verify(renderer, org.mockito.Mockito.atLeastOnce()).render(data.capture());
        String code = jdbc.queryForObject("SELECT staff_code FROM app.staff_profile WHERE tenant_id=? AND staff_profile_id=?", String.class, tenant, who.profile());
        return data.getAllValues().stream().filter(item -> item.staffCode().equals(code)).findFirst().orElseThrow();
    }

    /** Payroll's own calendar: the attendance rule. Leave uses the weekly off rules, here Saturday and Sunday. */
    private void payrollCalendar(String weeklyOff) {
        insert("institution_attendance_location", "institution_attendance_location_id", "institution_id,latitude,longitude", college, 12.9, 77.6);
        UUID rule = insert("staff_attendance_rule", "staff_attendance_rule_id", "institution_id,effective_from,shift_start_time,shift_end_time",
                college, today.minusYears(1), java.sql.Time.valueOf("09:00:00"), java.sql.Time.valueOf("17:00:00"));
        jdbc.update("UPDATE app.staff_attendance_rule SET weekly_off_days=?::smallint[] WHERE tenant_id=? AND staff_attendance_rule_id=?", weeklyOff, tenant, rule);
    }

    private void salaryAndWork(Actor who, YearMonth month, int workingDays, LocalDate leaveFrom, LocalDate leaveTo) {
        salary(who, month.atDay(1), String.valueOf(workingDays * 1000));
        attendance(who, month, leaveFrom, leaveTo);
    }

    private void salary(Actor who, LocalDate from, String basic) {
        UUID assignment = UUID.randomUUID();
        UUID approval = insert("approval_request", "approval_request_id", "institution_id,process_code,subject_type,subject_id,requested_by_user_id,requester_active_role,status,final_decided_at",
                college, "NON_TEACHING_LEAVE_COLLEGE", "SALARY_ASSIGNMENT", assignment, office, "HR_MANAGER", "APPROVED", java.sql.Timestamp.from(java.time.Instant.now()));
        jdbc.update("""
                INSERT INTO app.staff_salary_assignment(tenant_id,staff_salary_assignment_id,institution_id,staff_profile_id,revision_no,effective_from,
                    basic_amount,approval_request_id,change_reason,created_by) VALUES (?,?,?,?,1,?,?,?,'Joining',?)
                """, tenant, assignment, college, who.profile(), from, new BigDecimal(basic), approval, office);
        jdbc.update("""
                INSERT INTO app.staff_salary_assignment_decision(tenant_id,salary_assignment_decision_id,institution_id,staff_salary_assignment_id,
                    approval_request_id,decision,decided_by) VALUES (?,?,?,?,?,'APPROVED',?)
                """, tenant, UUID.randomUUID(), college, assignment, approval, office);
    }

    /** Present on every day of the month that payroll counts as a working day, except during the leave. */
    private void attendance(Actor who, YearMonth month, LocalDate leaveFrom, LocalDate leaveTo) {
        Integer[] off = jdbc.queryForObject("SELECT weekly_off_days::int[] FROM app.staff_attendance_rule WHERE tenant_id=? AND institution_id=?",
                (rs, n) -> (Integer[]) rs.getArray(1).getArray(), tenant, college);
        month.atDay(1).datesUntil(month.plusMonths(1).atDay(1))
                .filter(day -> !List.of(off).contains(day.getDayOfWeek().getValue()) && (day.isBefore(leaveFrom) || day.isAfter(leaveTo)))
                .forEach(day -> insert("staff_daily_attendance", "staff_daily_attendance_id", "institution_id,staff_user_id,attendance_date,status",
                        college, who.user(), day, "PRESENT"));
    }

    // ---------------------------------------------------------------- cancelling

    @Test
    void staffCancelTheirOwnLeaveBeforeItStartsEvenWhenThePolicyWasSwitchedOff() {
        seed(false);
        Actor teacher = staff("ASSISTANT_PROFESSOR", null), cover = staff("ASSISTANT_PROFESSOR", null);
        Actor hr = staff("HR_MANAGER", null), principal = staff("PRINCIPAL_COLLEGE", null), clerk = staff("OFFICE_STAFF", null);
        balance(clerk, "5");
        LocalDate monday = today.plusDays(7).with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        asApplication();
        UUID id = as(clerk, () -> submit(clerk, casual, monday, monday.plusDays(1)));
        approve(id, hr, principal);
        assertThat(used(clerk)).isEqualByComparingTo("2");
        asOwner();
        insert("leave_delegation", "leave_delegation_id", "institution_id,leave_request_id,delegator_staff_profile_id,delegate_staff_profile_id,start_date,end_date",
                college, id, clerk.profile(), cover.profile(), monday, monday.plusDays(1));
        jdbc.update("UPDATE app.staff_leave_policy SET is_active=false WHERE tenant_id=?", tenant);
        jdbc.update("UPDATE app.leave_type SET status='RETIRED' WHERE tenant_id=? AND leave_type_id=?", tenant, casual);
        asApplication();

        refused("CANCEL_REASON_REQUIRED", () -> cancelOwn(clerk, id, "  "));
        assertThatThrownBy(() -> cancelOwn(teacher, id, "Not needed any more")).isInstanceOf(ResourceNotFoundException.class);
        verify(substitutes, never()).endForLeave(any(), any(), any());
        assertThat(cancelOwn(clerk, id, "Not needed any more").payrollMonthsToCheck()).isEmpty();
        assertThat(row(id)).containsEntry("status", "CANCELLED").containsEntry("cancel_reason", "Not needed any more").containsEntry("cancelled_by", clerk.user());
        verify(substitutes).endForLeave(tenant, id, clerk.user());
        assertThat(used(clerk)).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("SELECT status FROM app.leave_delegation WHERE tenant_id=?", String.class, tenant)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT status FROM app.approval_request WHERE tenant_id=? AND subject_id=?", String.class, tenant, id)).isEqualTo("CANCELLED");
        verify(notifier).notify(eq(tenant), eq(principal.user()), eq(college), eq("LEAVE_CANCELLED"), anyString(), anyString(), any(), eq(id), any(), any(), anyString());
        refused("LEAVE_NOT_CANCELLABLE", () -> cancelOwn(clerk, id, "Not needed any more"));
        assertThat(used(clerk)).isEqualByComparingTo("0");
    }

    @Test
    void afterTheStartOnlyTheFinalApproverCancels() {
        seed(false);
        Actor clerk = staff("OFFICE_STAFF", null), hr = staff("HR_MANAGER", null), principal = staff("PRINCIPAL_COLLEGE", null);
        Actor otherPrincipal = person("PRINCIPAL_COLLEGE", UserType.STAFF, ScopeType.INSTITUTION, other, null), officer = staff("PAYROLL_OFFICER", null);
        balance(clerk, "5");
        LocalDate monday = mondayLastMonth();
        payrollRun(officer, clerk, monday.withDayOfMonth(1), "DRAFT");
        asApplication();
        UUID id = as(clerk, () -> submit(clerk, casual, monday, monday.plusDays(1)));
        UUID waiting = as(clerk, () -> submit(clerk, casual, monday.plusDays(3), monday.plusDays(3)));
        denied(() -> cancelFinal(principal, waiting));
        approve(id, hr, principal);
        refused("FINAL_APPROVER_REQUIRED", () -> cancelOwn(clerk, id, "Not needed any more"));
        for (Actor wrong : List.of(clerk, hr)) denied(() -> cancelFinal(wrong, id));
        assertThatThrownBy(() -> cancelFinal(otherPrincipal, id)).isInstanceOf(ResourceNotFoundException.class);
        LocalDate shownFrom = today.minusDays(60);
        assertThat(as(principal, () -> cancels.cancellableByFinalApprover(tenant, principal.user()))).hasSize(monday.plusDays(1).isBefore(shownFrom) ? 0 : 1);
        assertThat(as(hr, () -> cancels.cancellableByFinalApprover(tenant, hr.user()))).isEmpty();
        assertThat(cancelFinal(principal, id).payrollMonthsToCheck()).hasSize(1);
        verify(substitutes).endForLeave(tenant, id, principal.user());
        assertThat(row(id)).containsEntry("status", "CANCELLED").containsEntry("cancelled_by", principal.user());
        assertThat(used(clerk)).isEqualByComparingTo("0");
        verify(notifier).notify(eq(tenant), eq(clerk.user()), eq(college), eq("LEAVE_CANCELLED"), anyString(), anyString(), any(), eq(id), any(), any(), anyString());
    }

    // ---------------------------------------------------------------- student leave (UD-54)

    @Test
    void theStudentLeaveListFollowsTheRoleAndHidesThePaperFromOthers() {
        seed(false);
        Actor admin = staff("COLLEGE_ADMIN", null), hod = staff("HEAD_OF_DEPARTMENT", physics), principal = staff("PRINCIPAL_COLLEGE", null);
        Actor owner = person("MANAGEMENT", UserType.STAFF, ScopeType.TENANT, null, null);
        Actor otherAdmin = person("COLLEGE_ADMIN", UserType.STAFF, ScopeType.INSTITUTION, other, null);
        Actor teacher = staff("SUBJECT_TEACHER", null), idle = staff("SUBJECT_TEACHER", null), hr = staff("HR_MANAGER", null);
        Actor coordinator = staff("DEPARTMENT_COORDINATOR", physics), artsCoordinator = staff("DEPARTMENT_COORDINATOR", arts);
        jdbc.update("UPDATE app.department SET hod_staff_assignment_id=? WHERE tenant_id=? AND department_id=?", hod.staffAssignment(), tenant, physics);
        insert("subject_allocation", "subject_allocation_id", "institution_id,course_offering_id,section_id,staff_assignment_id", college, offering, section, teacher.staffAssignment());
        Pupil asha = pupil("Asha", section), bala = pupil("Bala_1", otherSection);
        LocalDate monday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        // One paper is a leave document, the other was uploaded as a medical paper; both are student leave papers.
        UUID paper = paper(asha.parent(), "LEAVE_DOCUMENT"), medical = paper(bala.parent(), "ATTENDANCE_MEDICAL_EXEMPTION");
        asApplication();
        UUID first = apply(asha, monday, monday.plusDays(3), paper), second = apply(bala, monday, monday.plusDays(3), medical);

        for (Actor full : List.of(admin)) {
            assertThat(list(full, null).items()).hasSize(2).allSatisfy(r -> {
                assertThat(r.detailsVisible()).isTrue();
                assertThat(r.documentFileId()).isNotNull();
                assertThat(r.reason()).isEqualTo("High fever");
            });
        }
        assertThat(list(owner, null).items()).hasSize(2).allSatisfy(LeaveFeaturesIT::hidden);
        assertThat(list(coordinator, null).items()).hasSize(2).allSatisfy(LeaveFeaturesIT::hidden);
        assertThat(list(artsCoordinator, null).items()).isEmpty();
        assertThat(list(teacher, null).items()).singleElement().satisfies(r -> { hidden(r); assertThat(r.leaveRequestId()).isEqualTo(first); });
        assertThat(list(idle, null).items()).isEmpty();
        assertThat(list(otherAdmin, null).items()).isEmpty();
        denied(() -> list(otherAdmin, college));
        for (Actor none : List.of(hr, hod, principal)) denied(() -> list(none, null));
        assertThat(search(admin, "bala_1", null).items()).singleElement().satisfies(r -> assertThat(r.leaveRequestId()).isEqualTo(second));
        assertThat(search(admin, "a_ha", null).items()).isEmpty();
        assertThat(search(admin, "", "APPROVED").totalCount()).isZero();
        StudentLeaveListService.Page page = as(admin, () -> studentList.list(tenant, admin.principal(), new StudentLeaveListService.Filter(null, null, monday, monday, null, 2, 1)));
        assertThat(page.totalCount()).isEqualTo(2);
        assertThat(page.items()).hasSize(1);

        // The files module gives the same answer, whatever the purpose of the file and the other rights of the person.
        for (UUID file : List.of(paper, medical)) {
            for (Actor wrong : List.of(owner, coordinator, teacher, hr, principal, otherAdmin)) {
                assertThatThrownBy(() -> open(wrong, file)).as(wrong.role()).isInstanceOfAny(UnauthorizedException.class, ResourceNotFoundException.class);
            }
        }
        verify(audit, never()).record(paperView(paper));
        open(admin, paper);
        open(hod, paper);
        open(asha.parent(), paper);
        verify(audit, times(3)).record(paperView(paper));
        open(admin, medical);
        verify(audit).record(paperView(medical));

        // The approval screen names the paper only to someone who may open it.
        UUID request = requestOf(first);
        assertThat(as(hod, () -> inbox.getApprovalRequest(tenant, request, hod.principal())).subject().documentFileId()).isEqualTo(paper);
        assertThat(as(principal, () -> inbox.getApprovalRequest(tenant, request, principal.principal())).subject().documentFileId()).isNull();
    }

    @Test
    void theFinalApproverCancelsAStartedStudentLeaveAndTheRegisterGoesBack() {
        seed(true);
        Actor principal = staff("SCHOOL_PRINCIPAL", null), classTeacher = staff("CLASS_TEACHER", null), otherTeacher = staff("CLASS_TEACHER", null);
        insert("class_teacher_assignment", "class_teacher_assignment_id", "institution_id,section_id,staff_assignment_id,effective_from", college, section, classTeacher.staffAssignment(), today.minusMonths(1));
        jdbc.update("UPDATE app.section SET class_teacher_user_id=? WHERE tenant_id=? AND section_id=?", classTeacher.user(), tenant, section);
        Pupil asha = pupil("Asha", section);
        asApplication();
        // Today, or the last Friday when the test runs at a weekend.
        LocalDate day = today.getDayOfWeek().getValue() > 5 ? today.with(TemporalAdjusters.previous(DayOfWeek.FRIDAY)) : today;
        UUID id = apply(asha, day, day, null);
        decide(classTeacher, requestOf(id), 1, "APPROVED", null);
        assertThat(row(id)).containsEntry("status", "APPROVED");
        asOwner();
        UUID session = insert("attendance_session", "attendance_session_id", "institution_id,section_id,session_kind,attendance_date,academic_year,held_status,marked_by_user_id,marked_as",
                college, section, "SCHOOL_FIRST_HALF", day, today.minusMonths(6).getYear(), "HELD", classTeacher.user(), "ASSIGNED");
        UUID entry = insert("attendance_entry", "attendance_entry_id", "institution_id,attendance_session_id,enrollment_id,academic_year,status,recorded_via,recorded_by_user_id",
                college, session, asha.enrollment(), today.minusMonths(6).getYear(), "ABSENT", "MANUAL", classTeacher.user());
        assertThat(entryStatus(entry)).isEqualTo("ON_APPROVED_LEAVE");
        asApplication();
        assertThatThrownBy(() -> cancelOwn(asha.parent(), id, "Came to school")).isInstanceOf(ResourceNotFoundException.class);
        for (Actor wrong : List.of(otherTeacher, principal)) denied(() -> cancelFinal(wrong, id));
        assertThat(as(classTeacher, () -> cancels.cancellableByFinalApprover(tenant, classTeacher.user()))).singleElement()
                .satisfies(item -> assertThat(item.kind()).isEqualTo("STUDENT"));
        cancelFinal(classTeacher, id);
        assertThat(row(id)).containsEntry("status", "CANCELLED");
        assertThat(entryStatus(entry)).isEqualTo("ABSENT");
    }

    // ---------------------------------------------------------------- calls

    private static void hidden(StudentLeaveListService.Row row) {
        assertThat(row.detailsVisible()).isFalse();
        assertThat(row.reason()).isNull();
        assertThat(row.documentFileId()).isNull();
        assertThat(row.status()).isEqualTo("PENDING");
        assertThat(row.fromDate()).isNotNull();
    }

    private AuditEntry paperView(UUID file) {
        return org.mockito.ArgumentMatchers.argThat(e -> e != null && e.eventType() == AuditEventType.SENSITIVE_VIEW
                && "STUDENT_LEAVE_VIEW".equals(e.actionCode()) && file.equals(e.entityId()));
    }

    private StudentLeaveListService.Page list(Actor who, UUID institution) {
        return as(who, () -> studentList.list(tenant, who.principal(), new StudentLeaveListService.Filter(institution, null, null, null, null, null, null)));
    }

    private StudentLeaveListService.Page search(Actor who, String text, String status) {
        return as(who, () -> studentList.list(tenant, who.principal(), new StudentLeaveListService.Filter(null, status, null, null, text, null, null)));
    }

    private Object open(Actor who, UUID file) { return as(who, () -> files.download(who.principal(), file)); }

    private UUID apply(Pupil pupil, LocalDate from, LocalDate to, UUID paper) {
        return as(pupil.parent(), () -> studentLeave.apply(tenant, pupil.parent().principal(),
                new StudentLeaveCreateRequest(pupil.enrollment(), from, to, "FULL_DAY", "High fever", paper, null))).leaveRequestId();
    }

    private UUID submit(Actor who, UUID type, LocalDate from, LocalDate to) {
        LeaveRequestResponse made = leave.submit(tenant, who.principal(), new LeaveRequestCreateRequest(type, from, to, "FULL_DAY", null, "Family work", null, null));
        assertThat(made.status()).isEqualTo("PENDING");
        return made.leaveRequestId();
    }

    private void approve(UUID leaveId, Actor... approvers) {
        int step = 1;
        for (Actor approver : approvers) decide(approver, requestOf(leaveId), step++, "APPROVED", null);
        assertThat(row(leaveId)).containsEntry("status", "APPROVED");
    }

    private Object decide(Actor who, UUID request, int step, String decision, String remark) {
        return as(who, () -> inbox.decideApproval(tenant, request, new DecideApprovalRequestDto((short) step, decision, remark, null), who.principal()));
    }

    private Object confirm(Actor who, UUID id) {
        return as(who, () -> { unpaid.confirm(tenant, who.user(), id); return id; });
    }

    private StaffLeaveCancelService.CancelResult cancelOwn(Actor who, UUID id, String reason) {
        return as(who, () -> cancels.cancelOwn(tenant, who.user(), id, reason));
    }

    private StaffLeaveCancelService.CancelResult cancelFinal(Actor who, UUID id) {
        return as(who, () -> cancels.cancelByFinalApprover(tenant, who.user(), id, "Came to work instead"));
    }

    private <T> T as(Actor who, Supplier<T> call) {
        String scope = who.scope() == ScopeType.TENANT ? "ALL" : "LIST";
        TenantContext.set(tenant, IsolationMode.SHARED, null, scope, who.institution() == null ? Set.of() : Set.of(who.institution()),
                who.role(), who.scope(), who.assignment(), false);
        gucs(scope, who.institution() == null ? "" : who.institution().toString());
        try {
            T result = call.get();
            em.flush();
            onTheTransactionClock();
            return result;
        } finally {
            em.clear();
            TenantContext.clear();
            gucs("LIST", college + "," + other);
        }
    }

    /**
     * Java writes "created at" with its own clock while the database keeps the time this one long transaction started,
     * so a later change in the same transaction would look older than its row. In the product each call has its own.
     */
    private void onTheTransactionClock() {
        for (String table : List.of("approval_request", "approval_step")) {
            jdbc.update("UPDATE app." + table + " SET created_at=created_at-interval '1 hour' WHERE tenant_id=? AND created_at>now()"
                    + (table.equals("approval_step") ? " AND decision='PENDING'" : ""), tenant); // a decided step cannot be changed
        }
    }

    private void refused(String code, Supplier<?> call) {
        jdbc.execute("SAVEPOINT before_refusal");
        assertThatThrownBy(call::get).isInstanceOfSatisfying(BusinessRuleViolationException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
        em.clear();
        jdbc.execute("ROLLBACK TO SAVEPOINT before_refusal");
    }

    private void denied(Supplier<?> call) {
        assertThatThrownBy(call::get).isInstanceOfAny(UnauthorizedException.class, SelfApprovalForbiddenException.class);
    }

    private void gucs(String scope, String institutions) {
        jdbc.queryForList("SELECT set_config('app.tenant_id',?,true),set_config('app.institution_scope',?,true),set_config('app.institution_ids',?,true)",
                tenant.toString(), scope, institutions);
    }

    private void asApplication() {
        jdbc.execute("SET LOCAL ROLE edu_app");
        assertThat(jdbc.queryForObject("SELECT current_user::text", String.class)).isEqualTo("edu_app");
    }

    private void asOwner() { jdbc.execute("RESET ROLE"); }

    // ---------------------------------------------------------------- reads

    private Map<String, Object> row(UUID leaveId) {
        return jdbc.queryForMap("SELECT * FROM app.leave_request WHERE tenant_id=? AND leave_request_id=?", tenant, leaveId);
    }

    private UUID requestOf(UUID leaveId) { return (UUID) row(leaveId).get("approval_request_id"); }

    private BigDecimal used(Actor who) {
        return jdbc.queryForObject("SELECT used_days FROM app.leave_balance WHERE tenant_id=? AND staff_profile_id=?", BigDecimal.class, tenant, who.profile());
    }

    private UUID runRequest(UUID run) {
        return jdbc.queryForObject("SELECT approval_request_id FROM app.payroll_run WHERE tenant_id=? AND payroll_run_id=?", UUID.class, tenant, run);
    }

    private String runStatus(UUID run) {
        return jdbc.queryForObject("SELECT status FROM app.payroll_run WHERE tenant_id=? AND payroll_run_id=?", String.class, tenant, run);
    }

    private String entryStatus(UUID entry) {
        return jdbc.queryForObject("SELECT status FROM app.attendance_entry WHERE tenant_id=? AND attendance_entry_id=?", String.class, tenant, entry);
    }

    private LocalDate mondayLastMonth() {
        return today.minusMonths(1).withDayOfMonth(1).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY)).plusWeeks(1);
    }

    // ---------------------------------------------------------------- data

    private void seed(boolean asSchool) {
        school = asSchool;
        gucs("LIST", college + "," + other);
        jdbc.update("INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES (?,?)", tenant, school ? "STANDALONE_SCHOOL" : "UNIVERSITY_GROUP");
        jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,'STAFF','Office',?,'ACTIVE',?,?)",
                tenant, office, office + "@example.test", office, office);
        for (UUID id : List.of(college, other)) {
            jdbc.update("INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,status,created_by,updated_by) VALUES (?,?,?,?,?,'DRAFT',?,?)",
                    tenant, id, school ? "SCHOOL" : "COLLEGE", id.equals(college) ? "INS01" : "INS02", id.equals(college) ? "Main" : "Other", office, office);
        }
        year = insert("academic_session", "academic_session_id", "institution_id,session_label,start_date,end_date,academic_year,status",
                college, "Year now", today.minusMonths(6), today.plusMonths(5), today.minusMonths(6).getYear(), "ACTIVE");
        if (school) {
            UUID five = insert("school_class", "class_id", "institution_id,class_name", college, "5");
            section = insert("section", "section_id", "institution_id,academic_session_id,class_id,section_name", college, year, five, "A");
        } else {
            physics = insert("department", "department_id", "institution_id,department_code,department_name", college, "PHY", "Physics");
            arts = insert("department", "department_id", "institution_id,department_code,department_name", college, "ART", "Arts");
            UUID program = insert("program", "program_id", "institution_id,department_id,program_code,program_name,duration_years", college, physics, "BSC", "BSc", 3);
            UUID programYear = insert("program_year", "program_year_id", "institution_id,program_id,year_number,label", college, program, 1, "Year 1");
            UUID semester = insert("semester", "semester_id", "institution_id,program_year_id,semester_number,label", college, programYear, 1, "Semester 1");
            section = insert("section", "section_id", "institution_id,academic_session_id,semester_id,section_name", college, year, semester, "A");
            otherSection = insert("section", "section_id", "institution_id,academic_session_id,semester_id,section_name", college, year, semester, "B");
            UUID subject = insert("subject", "subject_id", "institution_id,subject_code,subject_name", college, "OPT", "Optics");
            offering = insert("course_offering", "course_offering_id", "institution_id,academic_session_id,semester_id,subject_id", college, year, semester, subject);
        }
        casual = insert("leave_type", "leave_type_id", "institution_id,audience,leave_code,leave_name,tracks_balance,is_loss_of_pay", college, "STAFF", "CASUAL", "Casual leave", true, false);
        lossOfPay = insert("leave_type", "leave_type_id", "institution_id,audience,leave_code,leave_name,tracks_balance,is_loss_of_pay", college, "STAFF", "LOSS_OF_PAY", "Unpaid leave", false, true);
        for (UUID type : List.of(casual, lossOfPay)) {
            insert("staff_leave_policy", "staff_leave_policy_id", "institution_id,staff_category,leave_type_id,days_per_year,leave_year_start_month",
                    college, "NON_TEACHING", type, 12, yearStart());
        }
    }

    /** The leave year starts about six months ago, so no test date crosses its boundary. */
    private int yearStart() { return today.minusMonths(6).getMonthValue(); }

    private void balance(Actor who, String days) {
        insert("leave_balance", "leave_balance_id", "institution_id,staff_profile_id,leave_type_id,leave_year,credited_days,used_days,credited_by",
                college, who.profile(), casual, today.minusMonths(6).getYear(), new BigDecimal(days), 0, office);
    }

    private UUID approvedLeave(Actor who, LocalDate from, LocalDate to, String unpaidDays, boolean waitsForHr) {
        UUID id = UUID.randomUUID();
        UUID approval = insert("approval_request", "approval_request_id", "institution_id,process_code,subject_type,subject_id,requested_by_user_id,requester_active_role,status,final_decided_at",
                college, "NON_TEACHING_LEAVE_COLLEGE", "LEAVE_REQUEST", id, who.user(), who.role(), "APPROVED", java.sql.Timestamp.from(java.time.Instant.now()));
        jdbc.update("""
                INSERT INTO app.leave_request(tenant_id,leave_request_id,institution_id,requested_by_user_id,for_staff_profile_id,leave_type_id,unit,
                    start_date,end_date,reason,days_counted,loss_of_pay_days,process_code,approval_request_id,status,submitted_at,
                    loss_of_pay_confirm_required,created_by,updated_by)
                VALUES (?,?,?,?,?,?,'FULL_DAY',?,?,'Family work',?,?,'NON_TEACHING_LEAVE_COLLEGE',?,'APPROVED',now(),?,?,?)
                """, tenant, id, college, who.user(), who.profile(), lossOfPay, from, to, new BigDecimal(unpaidDays), new BigDecimal(unpaidDays),
                approval, waitsForHr, office, office);
        return id;
    }

    private UUID payrollRun(Actor by, Actor payee, LocalDate month, String status) {
        UUID run = UUID.randomUUID();
        jdbc.update("INSERT INTO app.payroll_run(tenant_id,payroll_run_id,institution_id,payroll_month,status,created_by) VALUES (?,?,?,?,?,?)", tenant, run, college, month, status, by.user());
        jdbc.update("""
                INSERT INTO app.payroll_line(tenant_id,payroll_line_id,payroll_run_id,institution_id,staff_profile_id,working_days,basic_amount,earnings,
                    deductions,loss_of_pay_amount,gross_amount,net_amount,calculation_note) VALUES (?,?,?,?,?,22,1000,0,0,0,1000,1000,'Test')
                """, tenant, UUID.randomUUID(), run, college, payee.profile());
        return run;
    }

    private UUID paper(Actor by, String purpose) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.file_object(tenant_id,file_id,institution_id,purpose,storage_key,original_filename,content_type,size_bytes,sha256,scan_status,uploaded_by,created_by,updated_by) VALUES (?,?,?,?,?,'note.pdf','application/pdf',10,?,'CLEAN',?,?,?)",
                tenant, id, college, purpose, "key-" + id, "a".repeat(64), by.user(), by.user(), by.user());
        return id;
    }

    private Pupil pupil(String name, UUID inSection) {
        UUID profile = insert("student_profile", "student_profile_id", "institution_id,student_code,full_name,status", college, "S-" + ++number, name, "ACTIVE");
        UUID enrollment = insert("student_enrollment", "enrollment_id", "student_profile_id,institution_id,academic_session_id,section_id,started_on", profile, college, year, inSection, today.minusMonths(5));
        Actor parent = person(school ? "PARENT_SCHOOL" : "PARENT_COLLEGE", UserType.GUARDIAN, ScopeType.INSTITUTION, college, null);
        UUID guardian = insert("guardian_profile", "guardian_profile_id", "user_account_id,full_name,mobile", parent.user(), "Parent of " + name, "+919" + String.format("%09d", number));
        insert("student_guardian_link", "student_guardian_link_id", "student_profile_id,guardian_profile_id,relationship,is_primary,status", profile, guardian, "MOTHER", true, "ACTIVE");
        return new Pupil(enrollment, parent);
    }

    private Actor staff(String role, UUID department) {
        return person(role, UserType.STAFF, department == null ? ScopeType.INSTITUTION : ScopeType.DEPARTMENT, college, department);
    }

    /** A user with one role, holding exactly the actions the reference data gives that role. */
    private Actor person(String role, UserType type, ScopeType scope, UUID institution, UUID department) {
        UUID user = insert("user_account", "user_account_id", "user_type,display_name,email,status", type.name(), role, UUID.randomUUID() + "@example.test", "ACTIVE");
        UUID assignment = insert("user_role_assignment", "user_role_assignment_id", "user_account_id,role_definition_id,scope_type,institution_id,department_id,effective_from",
                user, role(role), scope.name(), institution, department, java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(86400)));
        UUID profile = null, staffAssignment = null;
        if (type == UserType.STAFF) {
            profile = insert("staff_profile", "staff_profile_id", "user_account_id,staff_code,full_name,staff_category", user, "T-" + ++number, role, "NON_TEACHING");
            staffAssignment = insert("staff_assignment", "staff_assignment_id", "staff_profile_id,institution_id,department_id,designation,effective_from",
                    profile, institution == null ? college : institution, department, "Staff", today.minusMonths(6));
        }
        return new Actor(user, new TenantPrincipal(tenant, user, type, role, false), role, assignment, scope, institution, profile, staffAssignment);
    }

    private UUID role(String code) {
        List<UUID> known = jdbc.queryForList("SELECT role_definition_id FROM app.role_definition WHERE tenant_id=? AND role_code=?", UUID.class, tenant, code);
        if (!known.isEmpty()) return known.get(0);
        UUID id = UUID.randomUUID();
        assertThat(jdbc.update("""
                INSERT INTO app.role_definition(tenant_id,role_definition_id,role_code,role_name,role_origin,role_level,base_standard_role,status,created_by,updated_by)
                SELECT ?,?,role_code,role_name,'STANDARD',role_level,role_code,'ACTIVE',?,? FROM ref.standard_role WHERE role_code=?
                """, tenant, id, office, office, code)).as("role " + code).isEqualTo(1);
        jdbc.update("""
                INSERT INTO app.role_action(tenant_id,role_action_id,role_definition_id,action_code,created_by,updated_by)
                SELECT ?::uuid,gen_random_uuid(),?::uuid,action_code,?::uuid,?::uuid
                  FROM (SELECT DISTINCT action_code FROM ref.standard_role_action WHERE role_code=?) a
                """, tenant, id, office, office, code);
        return id;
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
