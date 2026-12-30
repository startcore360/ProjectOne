package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

import com.edu360.api.academic.ExternalMarksUploadService.UploadRequest;
import com.edu360.api.approval.ApprovalInboxService;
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
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.SelfApprovalForbiddenException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.guardian.StudentGuardianLinkRepository;
import com.edu360.api.identity.UserType;
import com.edu360.api.institution.InstitutionRepository;
import com.edu360.api.institution.InstitutionService;
import com.edu360.api.institution.dto.InstitutionResponse;
import com.edu360.api.platform.PlanRepository;
import com.edu360.api.institution.LeaveApproverSettingRepository;
import com.edu360.api.institution.StaffAssignmentRepository;
import com.edu360.api.institution.StaffProfileRepository;
import com.edu360.api.rbac.ActionCatalogRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RoleActionRepository;
import com.edu360.api.rbac.RoleDefinitionRepository;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.UserRoleAssignmentRepository;
import com.edu360.api.rolldown.RoleRolldownDefaultRepository;
import com.edu360.api.rolldown.RoleRolldownOverrideRepository;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.StandaloneCollegePolicy;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;

import jakarta.persistence.EntityManager;

/**
 * College marks from the teacher or the outside file to the published result, on a real Postgres: submission, Head of
 * Department, Principal, publish and withdraw.
 *
 * The approval engine, its JPA repositories, the permission check and the grants are the real ones. The test data is
 * written by the login user; every service call runs as edu_app with row security on. One transaction, rolled back.
 * Run: set EDU360_T10_JDBC_URL, _USER and _PASSWORD (a superuser of a database with all migrations), then
 * mvnw -Dtest=CollegeMarksApprovalIT test
 */
@EnabledIfEnvironmentVariable(named = "EDU360_T10_JDBC_URL", matches = ".+")
class CollegeMarksApprovalIT {
    private final UUID tenant = UUID.randomUUID(), office = UUID.randomUUID(), college = UUID.randomUUID();
    private final LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
    private Connection connection;
    private JdbcTemplate jdbc;
    private EntityManager em;
    private LocalContainerEntityManagerFactoryBean factoryBean;
    private CollegeMarksSubmissionService marks;
    private ExternalMarksUploadService uploads;
    private ApprovalInboxService inbox;
    private ResultPublicationService results;
    private InstitutionService setup;
    private UUID physics, arts, section, offering, cycle, paper;
    private UUID asha, bala;
    private int number;

    private record Actor(UUID user, TenantPrincipal principal, String role, UUID assignment, ScopeType scope, UUID staffAssignment) {}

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
        marks = new CollegeMarksSubmissionService(jdbc, permissions);
        uploads = new ExternalMarksUploadService(jdbc, permissions, marks, new ExamPatternService(jdbc, null, null, audit));
        results = new ResultPublicationService(jdbc, permissions, requests, steps);
        TenantRepository tenants = mock(TenantRepository.class);
        when(tenants.findById(tenant)).thenAnswer(call -> {
            Tenant row = mock(Tenant.class);
            String type = jdbc.queryForObject("SELECT tenant_type FROM app.tenant_local WHERE tenant_id=?", String.class, tenant);
            when(row.getTenantType()).thenReturn(type);
            return Optional.of(row);
        });
        StandaloneCollegePolicy policy = new StandaloneCollegePolicy(tenants);
        routing.setStandaloneCollegePolicy(policy);
        marks.setStandaloneCollegePolicy(policy);
        StandaloneSchoolApprovals stepWriter = new StandaloneSchoolApprovals(mock(com.edu360.api.tenant.StandaloneSchoolPolicy.class), routing);
        stepWriter.setDataSource(source);
        results.setStandaloneCollegeApprovals(new StandaloneCollegeApprovals(policy, routing, stepWriter));
        setup = new InstitutionService(institutions, repositories.getRepository(LeaveApproverSettingRepository.class), tenants,
                mock(PlanRepository.class), permissions, audit, requests, steps, inbox);
        inbox.setOutcomeHandlers(List.of(new SchoolMarksApprovalOutcomeHandler(jdbc), new CollegeMarksApprovalOutcomeHandler(jdbc), results));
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

    // ---------------------------------------------------------------- the tests

    @Test
    void teacherThenHeadOfDepartmentThenPrincipalThenTheTenantWideControllerPublishes() {
        seed("UNIVERSITY_GROUP", true);
        Actor teacher = teacher();
        Actor hod = staff("HEAD_OF_DEPARTMENT", physics);
        Actor artsHod = staff("HEAD_OF_DEPARTMENT", arts);
        Actor principal = staff("PRINCIPAL_COLLEGE", null);
        Actor controller = person("CONTROLLER_OF_EXAMINATIONS", UserType.STAFF, ScopeType.TENANT, null, null);
        mark(asha, "61", teacher, "ENTERED");
        asApplication();

        refused("MARKS_NOT_READY", () -> as(teacher, () -> marks.submit(tenant, teacher.principal(), paper)));
        asOwner();
        mark(bala, null, teacher, "ENTERED");
        asApplication();
        as(teacher, () -> marks.submit(tenant, teacher.principal(), paper));
        UUID request = onlyRequest();
        assertThat(status(teacher)).containsEntry("status", "SUBMITTED").containsEntry("waitingFor", "the Head of Department");

        assertThat(inboxOf(hod)).containsExactly(request);
        assertThat(inboxOf(principal)).isEmpty();
        assertThat(inboxOf(artsHod)).isEmpty();
        assertThatThrownBy(() -> as(artsHod, () -> inbox.getApprovalRequest(tenant, request, artsHod.principal())))
                .isInstanceOf(ResourceNotFoundException.class);
        denied(() -> decide(artsHod, request, 1, "APPROVED", null));
        denied(() -> decide(principal, request, 1, "APPROVED", null));
        denied(() -> decide(teacher, request, 1, "APPROVED", null));
        refused("RESULT_NOT_APPROVED", () -> as(controller, () -> results.publishExamCycle(tenant, controller.principal(), college, cycle, section)));

        decide(hod, request, 1, "APPROVED", null);
        assertThat(markStatuses()).containsOnly("ENTERED");
        assertThat(inboxOf(hod)).isEmpty();
        denied(() -> decide(hod, request, 2, "APPROVED", null));
        assertThat(status(teacher)).containsEntry("waitingFor", "the Principal");

        assertThat(inboxOf(principal)).containsExactly(request);
        decide(principal, request, 2, "APPROVED", null);
        assertThat(markStatuses()).containsOnly("APPROVED");
        assertThat(status(teacher)).containsEntry("status", "APPROVED");

        Map<String, Object> published = as(controller, () -> results.publishExamCycle(tenant, controller.principal(), college, cycle, section));
        assertThat(published).containsEntry("status", "PUBLISHED");
        assertThat(as(controller, () -> results.publications(tenant, controller.principal(), college))).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("publisher_basis", "CONTROLLER"));
    }

    @Test
    void sentBackMarksCarryTheReasonAndCanBeSentAgain() {
        seed("UNIVERSITY_GROUP", true);
        Actor teacher = teacher();
        Actor hod = staff("HEAD_OF_DEPARTMENT", physics);
        Actor principal = staff("PRINCIPAL_COLLEGE", null);
        mark(asha, "61", teacher, "ENTERED");
        mark(bala, "48", teacher, "ENTERED");
        asApplication();
        as(teacher, () -> marks.submit(tenant, teacher.principal(), paper));
        UUID first = onlyRequest();
        refused("REJECTION_REMARK_REQUIRED", () -> decide(hod, first, 1, "REJECTED", " "));
        decide(hod, first, 1, "REJECTED", "Check Bala's total");
        assertThat(markStatuses()).containsOnly("REJECTED");
        assertThat(status(teacher)).containsEntry("status", "REJECTED").containsEntry("reason", "Check Bala's total");
        assertThat(inboxOf(principal)).isEmpty();

        as(teacher, () -> marks.submit(tenant, teacher.principal(), paper));
        refused("MARKS_ALREADY_SUBMITTED", () -> as(teacher, () -> marks.submit(tenant, teacher.principal(), paper)));
        UUID second = inboxOf(hod).get(0);
        decide(hod, second, 1, "APPROVED", null);
        decide(principal, second, 2, "APPROVED", null);
        assertThat(markStatuses()).containsOnly("APPROVED");
    }

    @Test
    void theHeadOfDepartmentsOwnPaperGoesStraightToThePrincipal() {
        seed("UNIVERSITY_GROUP", true);
        Actor hod = staff("HEAD_OF_DEPARTMENT", physics);
        teaches(hod);
        mark(asha, "61", hod, "ENTERED");
        mark(bala, "48", hod, "ENTERED");
        asApplication();
        refused("NO_APPROVER_AVAILABLE", () -> as(hod, () -> marks.submit(tenant, hod.principal(), paper)));
        asOwner();
        Actor principal = staff("PRINCIPAL_COLLEGE", null);
        asApplication();
        as(hod, () -> marks.submit(tenant, hod.principal(), paper));
        UUID request = onlyRequest();
        assertThat(jdbc.queryForList("SELECT decision FROM app.approval_step WHERE approval_request_id=? ORDER BY step_no", String.class, request))
                .containsExactly("SKIPPED", "PENDING");
        assertThat(jdbc.queryForObject("SELECT skip_reason FROM app.approval_step WHERE approval_request_id=? AND step_no=1", String.class, request))
                .isEqualTo(CollegeMarksSubmissionService.SKIP_SENT_BY_HOD);
        decide(principal, request, 2, "APPROVED", null);
        assertThat(markStatuses()).containsOnly("APPROVED");
    }

    @Test
    void marksAlreadyWithAnExaminerFinishTheOldWayFirst() {
        seed("UNIVERSITY_GROUP", true);
        Actor teacher = teacher();
        Actor examiner = staff("PROFESSOR", physics);
        staff("PRINCIPAL_COLLEGE", null);
        UUID old = mark(asha, "61", teacher, "MODERATION_PENDING");
        jdbc.update("UPDATE app.exam_mark SET external_examiner_user_id=? WHERE exam_mark_id=?", examiner.user(), old);
        mark(bala, "48", teacher, "ENTERED");
        asApplication();
        refused("MARKS_NOT_READY", () -> as(teacher, () -> marks.submit(tenant, teacher.principal(), paper)));
        List<Map<String, Object>> waiting = as(examiner, () -> marks.waitingForMyCheck(tenant, examiner.principal()));
        assertThat(waiting).singleElement().satisfies(row -> assertThat(row).containsEntry("exam_mark_id", old));
        assertThat(as(teacher, () -> marks.waitingForMyCheck(tenant, teacher.principal()))).isEmpty();
        refused("MARKS_APPROVE_IN_APPROVALS", () -> { marks.requireOldPathAllowed(tenant, old); return null; });
    }

    @Test
    void outsideMarksAreCheckedSavedWholeApprovedPublishedAndWithdrawn() {
        seed("STANDALONE_COLLEGE", false);
        Actor clerk = staff("EXAMINATION_CLERK", null);
        Actor hod = staff("HEAD_OF_DEPARTMENT", physics);
        Actor principal = staff("PRINCIPAL_COLLEGE", null);
        Actor admin = staff("COLLEGE_ADMIN", null);
        Actor teacher = teacher();
        asApplication();
        assertThat(String.valueOf(as(clerk, () -> uploads.template(tenant, clerk.principal(), paper, section)).get("csv")))
                .contains("\"ASHA\"").contains("\"BALA\"");
        denied(() -> as(teacher, () -> uploads.upload(tenant, teacher.principal(), file("ASHA,61\nBALA,AB", true))));

        Map<String, Object> checked = as(clerk, () -> uploads.upload(tenant, clerk.principal(), file("ASHA,101\nXX,5", true)));
        assertThat(checked).containsEntry("errorCount", 3);
        refused("EXTERNAL_MARKS_HAVE_ERRORS", () -> as(clerk, () -> uploads.upload(tenant, clerk.principal(), file("ASHA,61\nXX,5", false))));
        assertThat(markStatuses()).isEmpty();

        as(clerk, () -> uploads.upload(tenant, clerk.principal(), file("ASHA,61.5\nBALA,AB", false)));
        assertThat(markStatuses()).containsOnly("ENTERED").hasSize(2);
        assertThat(jdbc.queryForMap("SELECT source,source_file_name,status FROM app.exam_paper_submission WHERE tenant_id=?", tenant))
                .containsEntry("source", "EXTERNAL").containsEntry("source_file_name", "board.csv").containsEntry("status", "SUBMITTED");
        refused("MARKS_ALREADY_SUBMITTED", () -> as(clerk, () -> uploads.upload(tenant, clerk.principal(), file("ASHA,99\nBALA,99", false))));
        UUID request = onlyRequest();
        denied(() -> decide(clerk, request, 1, "APPROVED", null));
        decide(hod, request, 1, "APPROVED", null);
        decide(principal, request, 2, "APPROVED", null);
        assertThat(jdbc.queryForObject("SELECT marks_obtained FROM app.exam_mark WHERE student_profile_id=?", BigDecimal.class, asha))
                .isEqualByComparingTo("61.5");

        UUID publication = (UUID) as(admin, () -> results.publishExamCycle(tenant, admin.principal(), college, cycle, section)).get("result_publication_id");
        as(admin, () -> results.withdraw(tenant, admin.principal(), publication, "Wrong total"));
        UUID withdrawal = jdbc.queryForObject("SELECT approval_request_id FROM app.approval_request WHERE tenant_id=? AND process_code='RESULT_WITHDRAW_STANDALONE'", UUID.class, tenant);
        assertThat(jdbc.queryForObject("SELECT approver_role_code FROM app.approval_step WHERE approval_request_id=?", String.class, withdrawal))
                .isEqualTo("PRINCIPAL_COLLEGE");
        // A request saved before this fix holds the word "Principal". The real Principal must still be able to decide it.
        asOwner();
        jdbc.update("UPDATE app.approval_step SET approver_role_code='Principal' WHERE approval_request_id=?", withdrawal);
        asApplication();
        assertThat(inboxOf(principal)).containsExactly(withdrawal);
        assertThat(inboxOf(hod)).isEmpty();
        decide(principal, withdrawal, 1, "APPROVED", null);
        assertThat(jdbc.queryForObject("SELECT status FROM app.result_publication WHERE result_publication_id=?", String.class, publication))
                .isEqualTo("WITHDRAWN");
    }

    // ---------------------------------------------------------------- NB-16: who publishes is chosen per college

    private UUID publishAs(Actor who) {
        return (UUID) as(who, () -> results.publishExamCycle(tenant, who.principal(), college, cycle, section)).get("result_publication_id");
    }

    /** The version is read as the login user would see it: a real change always carries the current one. */
    private InstitutionResponse choose(Actor who, String publisher) {
        String version = "\"" + jdbc.queryForObject("SELECT row_version FROM app.institution WHERE institution_id=?", Integer.class, college) + "\"";
        return as(who, () -> setup.setResultPublisher(new RbacPrincipal(tenant, who.user()), college, version, publisher));
    }

    /** The gate in the database, asked directly: a server bug could not publish as the wrong post. */
    private void databaseRefusesPublisher(String basis) {
        jdbc.execute("SAVEPOINT gate");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO app.result_publication(tenant_id,result_publication_id,institution_id,exam_cycle_id,section_id,published_by_user_id,published_active_role,publisher_basis,created_by,updated_by) VALUES (?,gen_random_uuid(),?,?,?,?,?,?,?,?)",
                tenant, college, cycle, section, office, basis, basis, office, office)).hasMessageContaining("WRONG_PUBLISHER_FOR_MODE");
        jdbc.execute("ROLLBACK TO SAVEPOINT gate");
    }

    @Test
    void theUniversityChoosesWhoPublishesTheResultsOfACollege() {
        seed("UNIVERSITY_GROUP", false);
        Actor admin = staff("COLLEGE_ADMIN", null);
        Actor university = person("UNIVERSITY_ADMIN", UserType.STAFF, ScopeType.TENANT, null, null);
        mark(asha, "61", admin, "APPROVED");
        mark(bala, "48", admin, "APPROVED");
        asApplication();

        // Default: the College Admin, as before. No Controller yet, so the choice is refused.
        refused("NO_CONTROLLER_OF_EXAMINATIONS", () -> choose(university, "CONTROLLER"));
        asOwner();
        Actor controller = person("CONTROLLER_OF_EXAMINATIONS", UserType.STAFF, ScopeType.TENANT, null, null);
        asApplication();
        refused("WRONG_PUBLISHER_FOR_MODE", () -> publishAs(controller));
        databaseRefusesPublisher("CONTROLLER");
        denied(() -> choose(admin, "CONTROLLER"));

        assertThat(choose(university, "CONTROLLER").resultPublisher()).isEqualTo("CONTROLLER");
        refused("VERSION_CONFLICT", () -> as(university, () -> setup.setResultPublisher(new RbacPrincipal(tenant, university.user()), college, "\"1\"", "COLLEGE_ADMIN")));
        refused("WRONG_PUBLISHER_FOR_MODE", () -> publishAs(admin));
        databaseRefusesPublisher("COLLEGE_ADMIN");
        UUID first = publishAs(controller);
        refused("WRONG_WITHDRAWER_FOR_MODE", () -> as(admin, () -> results.withdraw(tenant, admin.principal(), first, "Wrong total")));
        as(controller, () -> results.withdraw(tenant, controller.principal(), first, "Wrong total"));
        refused("WRONG_PUBLISHER_FOR_MODE", () -> as(admin, () -> results.republish(tenant, admin.principal(), first)));
        assertThat(as(controller, () -> results.republish(tenant, controller.principal(), first))).containsEntry("status", "PUBLISHED");

        // Staff leave still reads its own mark, which this choice never changes.
        assertThat(jdbc.queryForObject("SELECT under_university FROM app.institution WHERE institution_id=?", Boolean.class, college)).isFalse();

        // An outside university: always the College Admin, whatever was chosen before.
        asOwner();
        jdbc.update("UPDATE app.institution SET external_university_mode=true WHERE institution_id=?", college);
        asApplication();
        refused("RESULT_PUBLISHER_NOT_ALLOWED", () -> choose(university, "COLLEGE_ADMIN"));
        databaseRefusesPublisher("CONTROLLER");
        UUID live = jdbc.queryForObject("SELECT result_publication_id FROM app.result_publication WHERE tenant_id=? AND status='PUBLISHED'", UUID.class, tenant);
        refused("WRONG_WITHDRAWER_FOR_MODE", () -> as(controller, () -> results.withdraw(tenant, controller.principal(), live, "Wrong total")));
    }

    @Test
    void aStandaloneCollegeCannotChooseTheController() {
        seed("STANDALONE_COLLEGE", false);
        Actor admin = person("COLLEGE_ADMIN", UserType.STAFF, ScopeType.TENANT, null, null);
        asApplication();
        refused("RESULT_PUBLISHER_NOT_ALLOWED", () -> choose(admin, "CONTROLLER"));
    }

    // ---------------------------------------------------------------- NB-17: a standalone college without a Principal

    @Test
    void withoutAPrincipalManagementDecidesMarksAndWithdrawal() { finishedBy("MANAGEMENT", "Management"); }

    @Test
    void withoutAPrincipalOrManagementTheGoverningBodyDecides() { finishedBy("GOVERNING_BODY_APPROVER", "the Governing Body Approver"); }

    private void finishedBy(String role, String words) {
        seed("STANDALONE_COLLEGE", false);
        Actor teacher = teacher();
        Actor hod = staff("HEAD_OF_DEPARTMENT", physics);
        Actor admin = staff("COLLEGE_ADMIN", null);
        mark(asha, "61", teacher, "ENTERED");
        mark(bala, "48", teacher, "ENTERED");
        asApplication();
        refused("NO_APPROVER_AVAILABLE", () -> as(teacher, () -> marks.submit(tenant, teacher.principal(), paper)));
        asOwner();
        Actor owner = person(role, UserType.STAFF, ScopeType.TENANT, null, null);
        asApplication();
        assertThat(String.valueOf(as(teacher, () -> marks.submit(tenant, teacher.principal(), paper)).get("message")))
                .contains("to the Head of Department, then " + words);
        UUID request = onlyRequest();
        assertThat(inboxOf(owner)).isEmpty();
        denied(() -> decide(owner, request, 1, "APPROVED", null));
        decide(hod, request, 1, "APPROVED", null);
        assertThat(status(teacher)).containsEntry("waitingFor", words);
        denied(() -> decide(admin, request, 2, "APPROVED", null));
        assertThat(inboxOf(owner)).containsExactly(request);
        decide(owner, request, 2, "APPROVED", null);
        assertThat(markStatuses()).containsOnly("APPROVED");

        UUID publication = publishAs(admin);
        as(admin, () -> results.withdraw(tenant, admin.principal(), publication, "Wrong total"));
        UUID withdrawal = inboxOf(owner).get(0);
        denied(() -> decide(admin, withdrawal, 1, "APPROVED", null));
        denied(() -> decide(hod, withdrawal, 1, "APPROVED", null));
        decide(owner, withdrawal, 1, "APPROVED", null);
        assertThat(jdbc.queryForObject("SELECT status FROM app.result_publication WHERE result_publication_id=?", String.class, publication))
                .isEqualTo("WITHDRAWN");
    }

    @Test
    void withAPrincipalManagementIsNotAskedAndNobodyApprovesTheirOwnMarks() {
        seed("STANDALONE_COLLEGE", false);
        Actor teacher = teacher();
        Actor owner = person("MANAGEMENT", UserType.STAFF, ScopeType.TENANT, null, null);
        Actor principal = staff("PRINCIPAL_COLLEGE", null);
        mark(asha, "61", teacher, "ENTERED");
        mark(bala, "48", teacher, "ENTERED");
        asApplication();
        as(teacher, () -> marks.submit(tenant, teacher.principal(), paper));
        UUID request = onlyRequest();
        assertThat(inboxOf(owner)).isEmpty();
        denied(() -> decide(owner, request, 2, "APPROVED", null));
        denied(() -> decide(teacher, request, 2, "APPROVED", null));
        assertThat(inboxOf(principal)).containsExactly(request);
        decide(principal, request, 2, "APPROVED", null);
        assertThat(markStatuses()).containsOnly("APPROVED");
    }

    @Test
    void aUniversityCollegeWithoutAPrincipalStillCannotSendMarks() {
        seed("UNIVERSITY_GROUP", false);
        Actor teacher = teacher();
        person("MANAGEMENT", UserType.STAFF, ScopeType.TENANT, null, null);
        mark(asha, "61", teacher, "ENTERED");
        mark(bala, "48", teacher, "ENTERED");
        asApplication();
        refused("NO_APPROVER_AVAILABLE", () -> as(teacher, () -> marks.submit(tenant, teacher.principal(), paper)));
    }

    @Test
    void outsideMarksOfAPaperWithPartsKeepEveryPart() {
        seed("UNIVERSITY_GROUP", true);
        Actor clerk = staff("EXAMINATION_CLERK", null);
        Actor hod = staff("HEAD_OF_DEPARTMENT", physics);
        Actor principal = staff("PRINCIPAL_COLLEGE", null);
        UUID scheme = insert("grading_scheme_version", "grading_scheme_version_id", "scheme_name,version_no,status,effective_from", "Ten point", 1, "ACTIVE", today.minusMonths(6));
        UUID rule = insert("exam_rule", "exam_rule_id", "institution_id,rule_name,grading_scheme_version_id,effective_from,status", college, "Rule", scheme, today.minusMonths(6), "ACTIVE");
        UUID pattern = insert("exam_pattern", "exam_pattern_id", "institution_id,exam_rule_id,pattern_name,grading_scheme_version_id", college, rule, "Theory and lab", scheme);
        insert("exam_pattern_component", "component_id", "institution_id,exam_pattern_id,component_name,is_internal,max_marks", college, pattern, "Theory", false, 70);
        insert("exam_pattern_component", "component_id", "institution_id,exam_pattern_id,component_name,is_internal,max_marks", college, pattern, "Lab", true, 30);
        jdbc.update("UPDATE app.exam_schedule SET exam_pattern_id=? WHERE exam_schedule_id=?", pattern, paper);
        asApplication();

        assertThat(as(clerk, () -> uploads.upload(tenant, clerk.principal(), file("ASHA,61\nBALA,AB", true)))).containsEntry("errorCount", 1);
        refused("EXTERNAL_MARKS_HAVE_ERRORS", () -> as(clerk, () -> uploads.upload(tenant, clerk.principal(), parts("ASHA,60,31\nBALA,50,20"))));
        as(clerk, () -> uploads.upload(tenant, clerk.principal(), parts("ASHA,60.5,30\nBALA,50,20")));
        assertThat(partMarks()).containsExactly("ASHA Lab 30.00 90.50", "ASHA Theory 60.50 90.50", "BALA Lab 20.00 70.00", "BALA Theory 50.00 70.00");

        decide(hod, onlyRequest(), 1, "REJECTED", "Bala was absent");
        as(clerk, () -> uploads.upload(tenant, clerk.principal(), parts("ASHA,55,30\nBALA,AB,AB")));
        assertThat(partMarks()).containsExactly("ASHA Lab 30.00 85.00", "ASHA Theory 55.00 85.00");
        UUID second = inboxOf(hod).get(0);
        decide(hod, second, 1, "APPROVED", null);
        decide(principal, second, 2, "APPROVED", null);
        assertThat(markStatuses()).containsOnly("APPROVED").hasSize(2);
    }

    private UploadRequest parts(String rows) {
        return new UploadRequest(paper, section, "board.csv", "student_code,Theory,Lab\n" + rows + "\n", false);
    }

    private List<String> partMarks() {
        return jdbc.queryForList("""
                SELECT concat_ws(' ', sp.student_code, c.component_name, mc.marks_obtained, em.marks_obtained)
                  FROM app.exam_mark_component mc JOIN app.exam_mark em USING (tenant_id, exam_mark_id)
                  JOIN app.exam_pattern_component c USING (tenant_id, component_id)
                  JOIN app.student_profile sp USING (tenant_id, student_profile_id)
                 WHERE mc.tenant_id = ? ORDER BY 1
                """, String.class, tenant);
    }

    // ---------------------------------------------------------------- calls

    private UploadRequest file(String rows, boolean checkOnly) {
        return new UploadRequest(paper, section, "board.csv", "student_code,marks\n" + rows + "\n", checkOnly);
    }

    /** One call as this person: what the service saved is written out and the session starts fresh, as in a real request. */
    private <T> T as(Actor who, Supplier<T> call) {
        em.clear();
        TenantContext.set(tenant, IsolationMode.SHARED, null, "LIST", Set.of(college), who.role(), who.scope(), who.assignment(), false);
        T answer = call.get();
        em.flush();
        em.clear();
        // The whole test is one transaction, so now() stands still; without this a later decision looks older than its request.
        asOwner();
        for (String table : List.of("approval_request", "approval_step", "exam_paper_submission")) {
            jdbc.update("UPDATE app." + table + " SET created_at=created_at-interval '1 hour' WHERE tenant_id=? AND created_at>now()"
                    + (table.equals("approval_step") ? " AND decision='PENDING'" : ""), tenant); // a decided step cannot be changed
        }
        asApplication();
        return answer;
    }

    private Object decide(Actor who, UUID request, int step, String decision, String remark) {
        return as(who, () -> inbox.decideApproval(tenant, request, new DecideApprovalRequestDto((short) step, decision, remark, null), who.principal()));
    }

    private List<UUID> inboxOf(Actor who) {
        return as(who, () -> inbox.listPendingApprovals(tenant, who.principal())).items().stream().map(i -> i.approvalRequestId()).toList();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> status(Actor who) {
        return ((List<Map<String, Object>>) as(who, () -> marks.status(tenant, who.principal(), paper)).get("sections")).get(0);
    }

    private UUID onlyRequest() {
        return jdbc.queryForObject("SELECT approval_request_id FROM app.approval_request WHERE tenant_id=?", UUID.class, tenant);
    }

    private List<String> markStatuses() {
        return jdbc.queryForList("SELECT status FROM app.exam_mark WHERE tenant_id=?", String.class, tenant);
    }

    private void refused(String code, Supplier<?> call) {
        jdbc.execute("SAVEPOINT before_refusal");
        assertThatThrownBy(call::get).isInstanceOfSatisfying(BusinessRuleViolationException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
        em.clear();
        jdbc.execute("ROLLBACK TO SAVEPOINT before_refusal");
    }

    private void denied(Supplier<?> call) {
        assertThatThrownBy(call::get).isInstanceOfAny(UnauthorizedException.class, SelfApprovalForbiddenException.class);
        em.clear();
    }

    private void asApplication() {
        jdbc.execute("SET LOCAL ROLE edu_app");
        assertThat(jdbc.queryForObject("SELECT current_user::text", String.class)).isEqualTo("edu_app");
    }

    private void asOwner() { jdbc.execute("RESET ROLE"); }

    // ---------------------------------------------------------------- data

    private Actor staff(String role, UUID department) {
        return person(role, UserType.STAFF, department == null ? ScopeType.INSTITUTION : ScopeType.DEPARTMENT, college, department);
    }

    private Actor teacher() {
        Actor teacher = staff("ASSISTANT_PROFESSOR", null);
        teaches(teacher);
        return teacher;
    }

    private void teaches(Actor who) {
        insert("subject_allocation", "subject_allocation_id", "institution_id,course_offering_id,section_id,staff_assignment_id",
                college, offering, section, who.staffAssignment());
    }

    /** A user with one role, holding exactly the actions the reference data gives that role. */
    private Actor person(String role, UserType type, ScopeType scope, UUID institution, UUID department) {
        UUID user = insert("user_account", "user_account_id", "user_type,display_name,email,status", type.name(), role, UUID.randomUUID() + "@example.test", "ACTIVE");
        UUID assignment = insert("user_role_assignment", "user_role_assignment_id", "user_account_id,role_definition_id,scope_type,institution_id,department_id,effective_from",
                user, role(role), scope.name(), institution, department, java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(86400)));
        UUID staffAssignment = null;
        if (type == UserType.STAFF) {
            UUID profile = insert("staff_profile", "staff_profile_id", "user_account_id,staff_code,full_name", user, "T-" + ++number, role);
            staffAssignment = insert("staff_assignment", "staff_assignment_id", "staff_profile_id,institution_id,department_id,designation,effective_from",
                    profile, college, department, "Staff", today.minusMonths(6));
        }
        return new Actor(user, new TenantPrincipal(tenant, user, type, role, false), role, assignment, scope, staffAssignment);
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

    /** A college with a Physics paper held yesterday, one section and two students; an Arts department beside it. */
    private void seed(String tenantType, boolean underUniversity) {
        jdbc.queryForList("SELECT set_config('app.tenant_id',?,true),set_config('app.institution_scope','LIST',true),set_config('app.institution_ids',?,true)",
                tenant.toString(), college.toString());
        jdbc.update("INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES (?,?)", tenant, tenantType);
        jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,'STAFF','Office',?,'ACTIVE',?,?)",
                tenant, office, office + "@example.test", office, office);
        jdbc.update("INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,status,under_university,result_publisher,created_by,updated_by) VALUES (?,?,'COLLEGE','COL01','College','DRAFT',?,?,?,?)",
                tenant, college, underUniversity, underUniversity ? "CONTROLLER" : "COLLEGE_ADMIN", office, office);
        UUID year = insert("academic_session", "academic_session_id", "institution_id,session_label,start_date,end_date,academic_year,status",
                college, "Year now", today.minusMonths(6), today.plusMonths(5), today.minusMonths(6).getYear(), "ACTIVE");
        physics = insert("department", "department_id", "institution_id,department_code,department_name", college, "PHY", "Physics");
        arts = insert("department", "department_id", "institution_id,department_code,department_name", college, "ART", "Arts");
        UUID program = insert("program", "program_id", "institution_id,department_id,program_code,program_name,duration_years", college, physics, "BSC", "BSc", 3);
        UUID programYear = insert("program_year", "program_year_id", "institution_id,program_id,year_number,label", college, program, 1, "Year 1");
        UUID semester = insert("semester", "semester_id", "institution_id,program_year_id,semester_number,label", college, programYear, 1, "Semester 1");
        section = insert("section", "section_id", "institution_id,academic_session_id,semester_id,section_name", college, year, semester, "A");
        UUID subject = insert("subject", "subject_id", "institution_id,subject_code,subject_name", college, "OPT", "Optics");
        offering = insert("course_offering", "course_offering_id", "institution_id,academic_session_id,semester_id,subject_id", college, year, semester, subject);
        cycle = insert("exam_cycle", "exam_cycle_id", "institution_id,academic_session_id,semester_id,cycle_name,cycle_type,start_date,end_date,status",
                college, year, semester, "Mid term", "MID_TERM", today.minusDays(1), today.minusDays(1), "SCHEDULED");
        paper = insert("exam_schedule", "exam_schedule_id", "exam_cycle_id,course_offering_id,exam_date,start_time,end_time,max_marks,pass_marks",
                cycle, offering, today.minusDays(1), java.time.LocalTime.of(10, 0), java.time.LocalTime.of(12, 0), 100, 35);
        asha = student("ASHA", year);
        bala = student("BALA", year);
    }

    private UUID student(String code, UUID year) {
        UUID profile = insert("student_profile", "student_profile_id", "institution_id,student_code,full_name", college, code, code);
        insert("student_enrollment", "enrollment_id", "student_profile_id,institution_id,academic_session_id,section_id,started_on", profile, college, year, section, today.minusMonths(5));
        return profile;
    }

    private UUID mark(UUID student, String value, Actor by, String status) {
        return insert("exam_mark", "exam_mark_id", "exam_schedule_id,student_profile_id,marks_obtained,is_absent,course_teacher_user_id,status",
                paper, student, value == null ? null : new BigDecimal(value), value == null, by.user(), status);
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
