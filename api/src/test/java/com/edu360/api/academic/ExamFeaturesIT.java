package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserType;
import com.edu360.api.portal.RolePortalReadController;
import com.edu360.api.rbac.ActionCatalog;
import com.edu360.api.rbac.ActionCatalogRepository;
import com.edu360.api.rbac.AssignmentStatus;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RoleActionRepository;
import com.edu360.api.rbac.RoleDefinition;
import com.edu360.api.rbac.RoleDefinitionId;
import com.edu360.api.rbac.RoleDefinitionRepository;
import com.edu360.api.rbac.RoleDefinitionStatus;
import com.edu360.api.rbac.RoleOrigin;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.UserRoleAssignment;
import com.edu360.api.rbac.UserRoleAssignmentId;
import com.edu360.api.rbac.UserRoleAssignmentRepository;
import com.edu360.api.selfservice.InAppNotifier;
import com.edu360.api.guardian.GuardianChildReadGuard;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

/**
 * Exam rules, exam patterns, marks by part and university exams on a real Postgres. The data is written by the login
 * user; every service call then runs as the application role edu_app with row security on, with the grants that the
 * reference data gives each role. All of it is one transaction that is rolled back.
 * Run: set EDU360_T10_JDBC_URL, _USER and _PASSWORD (a superuser of a database with all migrations), then
 * mvnw -Dtest=ExamFeaturesIT test
 */
@EnabledIfEnvironmentVariable(named = "EDU360_T10_JDBC_URL", matches = ".+")
class ExamFeaturesIT {
    private final UUID tenant = UUID.randomUUID(), office = UUID.randomUUID();
    private final UUID north = UUID.randomUUID(), south = UUID.randomUUID(), outside = UUID.randomUUID();
    private final LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
    private final InAppNotifier notifier = mock(InAppNotifier.class);
    private Connection connection;
    private JdbcTemplate jdbc;
    private ExamRuleService rules;
    private ExamPatternService patterns;
    private ExaminationService exams;
    private UniversityExamService university;
    private AuditLogService audit;
    private RolePortalReadController portal;
    private final StudentProfileRepository students = mock(StudentProfileRepository.class);
    private int number;
    private UUID year, scheme, northSemester, northSection, northPhysics;

    private record Actor(UUID user, TenantPrincipal principal, String role, UUID assignment, ScopeType scope, UUID institution, UUID staffAssignment) {}

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection(System.getenv("EDU360_T10_JDBC_URL"),
                System.getenv("EDU360_T10_JDBC_USER"), System.getenv("EDU360_T10_JDBC_PASSWORD"));
        connection.setAutoCommit(false);
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        PermissionEvaluatorService permissions = evaluator();
        audit = mock(AuditLogService.class);
        portal = new RolePortalReadController(jdbc, permissions, students, mock(GuardianChildReadGuard.class));
        ExamSetupAccess access = new ExamSetupAccess(jdbc, permissions);
        access.setInAppNotifier(notifier);
        rules = new ExamRuleService(jdbc, access, audit);
        patterns = new ExamPatternService(jdbc, access, rules, audit);
        exams = new ExaminationService(jdbc, permissions);
        exams.setExamPatterns(patterns);
        exams.setAuditLogService(audit);
        university = new UniversityExamService(jdbc, access, exams, audit);
        seed();
    }

    @AfterEach
    void undoEverything() throws Exception {
        TenantContext.clear();
        connection.rollback();
        connection.close();
    }

    // ---------------------------------------------------------------- rules

    @Test
    void theRegistrarSetsOneRuleForAllCollegesAndNobodyElseInTheUniversityCollegesCan() {
        Actor registrar = person("REGISTRAR", null), controller = person("CONTROLLER_OF_EXAMINATIONS", null);
        Actor owner = person("UNIVERSITY_ADMIN", null), collegeAdmin = person("COLLEGE_ADMIN", north), principal = person("PRINCIPAL_COLLEGE", north);
        asApplication();
        as(registrar);
        Map<String, Object> draft = rule(registrar, null, "Main rule", "20", "40");
        assertThat(draft).containsEntry("status", "DRAFT").containsEntry("institutionId", null).containsEntry("versionNo", 1);
        refused("EXAM_RULE_DRAFT_EXISTS", () -> rule(registrar, null, "main RULE", "10", "20"));
        refused("VALIDATION_FAILED", () -> rule(registrar, null, "Other", "50", "20"));
        refused("VALIDATION_FAILED", () -> rule(registrar, north, "Other", "10", "20"));
        UUID id = (UUID) draft.get("id");
        refused("VERSION_CONFLICT", () -> rules.update(tenant, registrar.principal(), id, request(null, null, "25", "40"), "9"));
        refused("IF_MATCH_REQUIRED", () -> rules.activate(tenant, registrar.principal(), id, null));
        Map<String, Object> edited = rules.update(tenant, registrar.principal(), id, request(null, null, "25", "40"), "1");
        assertThat((BigDecimal) edited.get("internalMinPercent")).isEqualByComparingTo("25");
        assertThat(rules.activate(tenant, registrar.principal(), id, version(edited))).containsEntry("status", "ACTIVE");
        refused("INVALID_STATUS_CHANGE", () -> rules.update(tenant, registrar.principal(), id, request(null, null, "30", "40"), "3"));

        Map<String, Object> second = rule(registrar, null, "Main rule", "30", "50");
        assertThat(second).containsEntry("versionNo", 2);
        rules.activate(tenant, registrar.principal(), (UUID) second.get("id"), version(second));
        assertThat(rules.get(tenant, registrar.principal(), id)).containsEntry("status", "RETIRED");
        assertThat(rules.active(tenant, north)).get().extracting(ExamRuleService.ActiveRule::id).isEqualTo(second.get("id"));
        assertThat(rules.list(tenant, registrar.principal(), null)).containsEntry("canSet", true).containsEntry("wholeUniversity", true);
        verify(notifier, never()).notify(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any());

        as(owner);
        assertThat(rules.list(tenant, owner.principal(), null)).containsEntry("canSet", true);
        assertThat(rule(owner, null, "Owner rule", null, "50")).containsEntry("status", "DRAFT");
        for (Actor other : List.of(controller, collegeAdmin, principal)) {
            as(other);
            denied(() -> rule(other, null, "Mine", "0", "100"));
            assertThat(rules.list(tenant, other.principal(), other.institution())).as(other.role()).containsEntry("canSet", false);
            assertThat(items(rules.list(tenant, other.principal(), other.institution()))).hasSize(3);
        }
    }

    @Test
    void theOwnerAdminOfAStandaloneCollegeSetsTheRuleAndThePrincipalIsTold() {
        standalone();
        Actor owner = person("COLLEGE_ADMIN", null), principal = person("PRINCIPAL_COLLEGE", north);
        asApplication();
        as(owner);
        Map<String, Object> draft = rule(owner, null, "College rule", null, "50");
        assertThat(draft).containsEntry("institutionId", north);
        assertThat(rules.activate(tenant, owner.principal(), (UUID) draft.get("id"), "1")).containsEntry("status", "ACTIVE");
        assertThat(rules.list(tenant, owner.principal(), north)).containsEntry("canSet", true).containsEntry("wholeUniversity", false);
        verify(notifier, atLeastOnce()).notify(eq(tenant), eq(principal.user()), eq(north), eq("GRADING_SCHEME_CHANGED"), anyString(), anyString(),
                eq("EXAM_RULE"), eq((UUID) draft.get("id")), eq(owner.user()), any(), anyString());
        as(principal);
        denied(() -> rule(principal, null, "Mine", null, "50"));
        as(owner);
        denied(() -> university.options(tenant, owner.principal()));
    }

    // ---------------------------------------------------------------- patterns

    @Test
    void aPatternStaysInsideTheRuleAndIsNeverEditedOnlyVersioned() {
        Actor registrar = person("REGISTRAR", null), admin = person("COLLEGE_ADMIN", north), other = person("COLLEGE_ADMIN", south);
        asApplication();
        as(admin);
        refused("EXAM_RULE_REQUIRED", () -> pattern(admin, "Theory paper", part("Test", true, "30", "10"), part("Theory", false, "70", "25")));
        activeRule(registrar, "20", "40");
        as(admin);
        refused("EXAM_PATTERN_OUTSIDE_RULE", () -> pattern(admin, "Theory paper", part("Test", true, "50", "10"), part("Theory", false, "50", "25")));
        refused("VALIDATION_FAILED", () -> pattern(admin, "Theory paper", part("Test", true, "30", "10"), part("test", false, "70", "25")));
        Map<String, Object> first = pattern(admin, "Theory paper", part("Test", true, "30", "10"), part("Theory", false, "70", "25"));
        assertThat(parts(first)).extracting(ExamPatternService.Part::name).containsExactly("Test", "Theory");
        refused("EXAM_PATTERN_NAME_USED", () -> pattern(admin, "theory PAPER", part("Test", true, "30", "10"), part("Theory", false, "70", "25")));
        ExamPatternService.VersionRequest changed = new ExamPatternService.VersionRequest(List.of(part("Test", true, "25", "10"), part("Theory", false, "75", "30")));
        Map<String, Object> second = patterns.newVersion(tenant, admin.principal(), (UUID) first.get("id"), changed, version(first));
        assertThat(second).containsEntry("versionNo", 2).containsEntry("status", "ACTIVE");
        refused("INVALID_STATUS_CHANGE", () -> patterns.newVersion(tenant, admin.principal(), (UUID) first.get("id"), changed, "2"));
        assertThat(items(patterns.list(tenant, admin.principal(), north))).extracting(row -> row.get("status")).containsExactly("ACTIVE", "RETIRED");
        assertThat(patterns.retire(tenant, admin.principal(), (UUID) second.get("id"), version(second))).containsEntry("status", "RETIRED");
        as(other);
        denied(() -> patterns.list(tenant, other.principal(), north));
        denied(() -> pattern(other, "Mine", part("Test", true, "30", "10"), part("Theory", false, "70", "25")));
        as(registrar);
        denied(() -> pattern(registrar, "Mine", part("Test", true, "30", "10"), part("Theory", false, "70", "25")));
    }

    // ---------------------------------------------------------------- papers and marks

    @Test
    void marksByPartMakeTheTotalAndThePatternIsFixedOnceMarksExist() {
        Actor registrar = person("REGISTRAR", null), admin = person("COLLEGE_ADMIN", north), teacher = person("PROFESSOR", north);
        teaches(teacher, northPhysics, northSection);
        UUID ann = student(), bob = student();
        asApplication();
        activeRule(registrar, "20", "40");
        as(admin);
        Map<String, Object> pattern = pattern(admin, "Theory paper", part("Test", true, "30", "10"), part("Theory", false, "70", "25"));
        UUID patternId = (UUID) pattern.get("id"), test = parts(pattern).get(0).componentId(), theory = parts(pattern).get(1).componentId();
        UUID cycle = cycle(admin, "Internal one");
        Map<String, Object> paper = exams.schedule(tenant, admin.principal(), new ExaminationService.ExamScheduleRequest(cycle, northPhysics, today,
                LocalTime.of(9, 0), LocalTime.of(12, 0), null, null, null, patternId));
        UUID paperId = (UUID) paper.get("exam_schedule_id");
        assertThat((BigDecimal) paper.get("max_marks")).isEqualByComparingTo("100");
        assertThat((BigDecimal) paper.get("pass_marks")).isEqualByComparingTo("35");

        as(teacher);
        refused("MARKS_PART_REQUIRED", () -> marks(teacher, paperId, ann, "50", false));
        refused("MARKS_PART_REQUIRED", () -> marks(teacher, paperId, ann, null, false, mark(test, "20")));
        refused("INVALID_MARKS", () -> marks(teacher, paperId, ann, null, false, mark(test, "31"), mark(theory, "50")));
        refused("MARKS_PART_TWICE", () -> marks(teacher, paperId, ann, null, false, mark(test, "3"), mark(test, "5")));
        refused("MARKS_PART_UNKNOWN", () -> marks(teacher, paperId, ann, null, false, mark(UUID.randomUUID(), "3")));
        refused("ABSENT_MARKS_CONFLICT", () -> marks(teacher, paperId, ann, null, true, mark(test, "3")));
        // The total sent by the browser is ignored.
        assertThat((BigDecimal) marks(teacher, paperId, ann, "99", false, mark(test, "20.5"), mark(theory, "50")).get("marks_obtained")).isEqualByComparingTo("70.5");
        assertThat((BigDecimal) marks(teacher, paperId, ann, null, false, mark(test, "21"), mark(theory, "50")).get("marks_obtained")).isEqualByComparingTo("71");
        marks(teacher, paperId, bob, null, true);
        Map<String, Object> sheet = exams.marksSheet(tenant, teacher.principal(), paperId);
        assertThat((List<?>) sheet.get("parts")).isEqualTo(parts(pattern));
        assertThat(sheetParts(sheet, ann)).hasSize(2);
        assertThat((BigDecimal) sheetParts(sheet, ann).get(test)).isEqualByComparingTo("21");
        assertThat(sheetParts(sheet, bob)).isEmpty();
        marks(teacher, paperId, ann, null, true);
        assertThat(sheetParts(exams.marksSheet(tenant, teacher.principal(), paperId), ann)).isEmpty();

        as(admin);
        refused("EXAM_PAPER_HAS_MARKS", () -> exams.updateSchedule(tenant, admin.principal(), paperId, new ExaminationService.ExamScheduleUpdateRequest(
                today, LocalTime.of(9, 0), LocalTime.of(12, 0), new BigDecimal("50"), new BigDecimal("20"), null, null, null)));
        assertThat(exams.schedules(tenant, admin.principal(), cycle)).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("marks_entered", 2L).containsEntry("marks_approved", 0L).containsEntry("exam_pattern_name", "Theory paper v1"));
    }

    @Test
    void aPaperWithoutAPatternWorksAsBeforeAndCanBeGivenOne() {
        Actor registrar = person("REGISTRAR", null), admin = person("COLLEGE_ADMIN", north), teacher = person("PROFESSOR", north);
        teaches(teacher, northPhysics, northSection);
        UUID ann = student();
        asApplication();
        activeRule(registrar, null, "40");
        as(admin);
        Map<String, Object> pattern = pattern(admin, "Theory paper", part("Test", true, "30", "10"), part("Theory", false, "70", "25"));
        UUID paper = (UUID) exams.schedule(tenant, admin.principal(), paper(cycle(admin, "Internal one"))).get("exam_schedule_id");
        LocalTime nine = LocalTime.of(9, 0), noon = LocalTime.of(12, 0);
        Map<String, Object> with = exams.updateSchedule(tenant, admin.principal(), paper, new ExaminationService.ExamScheduleUpdateRequest(
                today, nine, noon, null, null, null, null, (UUID) pattern.get("id")));
        assertThat((BigDecimal) with.get("max_marks")).isEqualByComparingTo("100");
        patterns.retire(tenant, admin.principal(), (UUID) pattern.get("id"), version(pattern));
        exams.updateSchedule(tenant, admin.principal(), paper, new ExaminationService.ExamScheduleUpdateRequest(
                today, nine, noon, null, null, null, null, (UUID) pattern.get("id")));
        exams.updateSchedule(tenant, admin.principal(), paper, new ExaminationService.ExamScheduleUpdateRequest(
                today, nine, noon, new BigDecimal("50"), new BigDecimal("20"), null, null));
        refused("EXAM_PATTERN_RETIRED", () -> exams.updateSchedule(tenant, admin.principal(), paper, new ExaminationService.ExamScheduleUpdateRequest(
                today, nine, noon, null, null, null, null, (UUID) pattern.get("id"))));
        as(teacher);
        refused("MARKS_PARTS_NOT_USED", () -> marks(teacher, paper, ann, null, false, mark(UUID.randomUUID(), "3")));
        assertThat((BigDecimal) marks(teacher, paper, ann, "33", false).get("marks_obtained")).isEqualByComparingTo("33");
        Map<String, Object> sheet = exams.marksSheet(tenant, teacher.principal(), paper);
        assertThat((List<?>) sheet.get("parts")).isEmpty();
        assertThat(sheetParts(sheet, ann)).isEmpty();
    }

    @Test
    void aDepartmentRoleSeesItsOwnPapersAndATeacherOfTheDepartmentEntersMarks() {
        UUID science = jdbc.queryForObject("SELECT department_id FROM app.department WHERE tenant_id=? AND institution_id=?", UUID.class, tenant, north), arts = UUID.randomUUID();
        jdbc.update("INSERT INTO app.department(tenant_id,department_id,institution_id,department_code,department_name,created_by,updated_by) VALUES (?,?,?,'ART','Arts',?,?)", tenant, arts, north, office, office);
        Actor admin = person("COLLEGE_ADMIN", north), hod = inDepartment("HEAD_OF_DEPARTMENT", science), artsHod = inDepartment("HEAD_OF_DEPARTMENT", arts);
        Actor teacher = inDepartment("PROFESSOR", science), artsTeacher = inDepartment("PROFESSOR", arts);
        teaches(teacher, northPhysics, northSection);
        UUID ann = student();
        asApplication();
        as(admin);
        UUID cycle = cycle(admin, "Internal one");
        UUID paper = (UUID) exams.schedule(tenant, admin.principal(), paper(cycle)).get("exam_schedule_id");

        as(hod);
        assertThat(exams.cycles(tenant, hod.principal(), north)).hasSize(1);
        assertThat(exams.schedules(tenant, hod.principal(), cycle)).singleElement().satisfies(row -> assertThat(row).containsEntry("can_enter_marks", false));
        denied(() -> exams.schedule(tenant, hod.principal(), paper(cycle)));
        denied(() -> exams.cycles(tenant, hod.principal(), south));
        refused("MARKS_SUBJECT_NOT_ALLOCATED", () -> exams.marksSheet(tenant, hod.principal(), paper));

        as(artsHod);
        assertThat(exams.schedules(tenant, artsHod.principal(), cycle)).isEmpty();

        as(teacher);
        assertThat(exams.schedules(tenant, teacher.principal(), cycle)).singleElement().satisfies(row -> assertThat(row).containsEntry("can_enter_marks", true));
        assertThat((BigDecimal) marks(teacher, paper, ann, "33", false).get("marks_obtained")).isEqualByComparingTo("33");
        as(artsTeacher);
        refused("MARKS_SUBJECT_NOT_ALLOCATED", () -> marks(artsTeacher, paper, ann, "40", false));
    }

    /** The same staff member, with the role held for one department of North. */
    private Actor inDepartment(String role, UUID department) {
        Actor who = person(role, north);
        jdbc.update("UPDATE app.user_role_assignment SET scope_type='DEPARTMENT',department_id=? WHERE tenant_id=? AND user_role_assignment_id=?", department, tenant, who.assignment());
        return new Actor(who.user(), who.principal(), role, who.assignment(), ScopeType.DEPARTMENT, north, who.staffAssignment());
    }

    // ---------------------------------------------------------------- university exams

    @Test
    void theControllerPlansOneExamForManyCollegesAndOnlyTheControllerChangesIt() {
        Actor controller = person("CONTROLLER_OF_EXAMINATIONS", null), admin = person("COLLEGE_ADMIN", north), registrar = person("REGISTRAR", null);
        asApplication();
        as(controller);
        Map<String, Object> options = university.options(tenant, controller.principal());
        assertThat(rows(options, "colleges")).extracting(row -> row.get("institutionId")).containsExactly(north, south);
        assertThat(rows(options, "courses")).singleElement().satisfies(row -> assertThat(row).containsEntry("programCode", "BSC").containsEntry("semesterNumber", 1));

        // South does not teach chemistry.
        UniversityExamService.ExamRequest both = exam(false, List.of(north, south), "phy", "CHE");
        Map<String, Object> preview = university.check(tenant, controller.principal(), both);
        assertThat(rows(preview, "matched")).hasSize(2);
        assertThat((List<?>) preview.get("notMatched")).singleElement().asString().contains("South").contains("CHE");
        refused("EXAM_UNIVERSITY_NOT_MATCHED", () -> university.create(tenant, controller.principal(), both));
        assertThat(university.list(tenant, controller.principal())).isEmpty();
        refused("EXAM_UNIVERSITY_COLLEGE", () -> university.create(tenant, controller.principal(), exam(true, List.of(north, outside), "PHY")));
        refused("EXAM_UNIVERSITY_NO_MATCH", () -> university.create(tenant, controller.principal(), exam(true, List.of(south), "CHE")));
        refused("VALIDATION_FAILED", () -> university.create(tenant, controller.principal(), exam(true, List.of(south), "PHY", "phy")));

        Map<String, Object> made = university.create(tenant, controller.principal(), exam(true, List.of(north, south), "PHY", "CHE"));
        assertThat(rows(made, "created")).extracting(row -> row.get("paperCount")).containsExactly(2, 1);
        UUID examId = (UUID) made.get("universityExamId"), northCycle = (UUID) rows(made, "created").get(0).get("examCycleId");
        assertThat(university.list(tenant, controller.principal())).singleElement().satisfies(row -> assertThat(rows(row, "colleges")).hasSize(2));
        refused("EXAM_UNIVERSITY_NO_MATCH", () -> university.create(tenant, controller.principal(), exam(true, List.of(north, south), "PHY")));

        // NB-14: the Controller holds the role for the whole university and reads any college's exams.
        assertThat(exams.cycles(tenant, controller.principal(), north)).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("cycle_type", "UNIVERSITY").containsEntry("schedule_owner", "CONTROLLER").containsEntry("university_exam_id", examId));
        List<Map<String, Object>> papers = exams.schedules(tenant, controller.principal(), northCycle);
        assertThat(papers).hasSize(2);
        UUID paper = (UUID) papers.get(0).get("exam_schedule_id");
        ExaminationService.ExamScheduleUpdateRequest later = new ExaminationService.ExamScheduleUpdateRequest(today.plusDays(9), LocalTime.of(10, 0),
                LocalTime.of(12, 0), new BigDecimal("80"), new BigDecimal("30"), null, null);

        as(admin);
        assertThat(exams.cycles(tenant, admin.principal(), north)).hasSize(1);
        assertThat(exams.schedules(tenant, admin.principal(), northCycle)).hasSize(2);
        denied(() -> exams.deleteCycle(tenant, admin.principal(), northCycle, null));
        denied(() -> exams.updateCycle(tenant, admin.principal(), northCycle, new ExaminationService.ExamCycleUpdateRequest("Mine", "INTERNAL", today, today.plusDays(10), null)));
        denied(() -> exams.updateSchedule(tenant, admin.principal(), paper, later));
        denied(() -> exams.deleteSchedule(tenant, admin.principal(), paper, null));
        denied(() -> exams.schedule(tenant, admin.principal(), paper(northCycle)));
        denied(() -> university.list(tenant, admin.principal()));
        denied(() -> university.delete(tenant, admin.principal(), examId));
        as(registrar);
        denied(() -> university.create(tenant, registrar.principal(), exam(true, List.of(north), "PHY")));

        as(controller);
        denied(() -> cycle(controller, "College exam"));
        assertThat((BigDecimal) exams.updateSchedule(tenant, controller.principal(), paper, later).get("max_marks")).isEqualByComparingTo("80");
        exams.updateCycle(tenant, controller.principal(), northCycle, new ExaminationService.ExamCycleUpdateRequest("End exam", null, today, today.plusDays(12), null));
        assertThat(jdbc.queryForObject("SELECT cycle_type FROM app.exam_cycle WHERE exam_cycle_id=?", String.class, northCycle)).isEqualTo("UNIVERSITY");
        university.delete(tenant, controller.principal(), examId);
        assertThat(university.list(tenant, controller.principal())).isEmpty();
    }

    @Test
    void anAdminStillOnlyReachesTheOwnCollege() {
        Actor admin = person("COLLEGE_ADMIN", north), other = person("COLLEGE_ADMIN", south);
        asApplication();
        as(admin);
        UUID cycle = cycle(admin, "Internal one");
        assertThat(exams.cycles(tenant, admin.principal(), north)).hasSize(1);
        refused("EXAM_CYCLE_TYPE_INVALID", () -> exams.createCycle(tenant, admin.principal(), new ExaminationService.ExamCycleRequest(north, year, northSemester, "X", "UNIVERSITY", today, today)));
        exams.deleteCycle(tenant, admin.principal(), cycle, null);
        as(other);
        denied(() -> exams.cycles(tenant, other.principal(), north));
    }

    // ---------------------------------------------------------------- publishing a university exam

    @Test
    void familiesSeeAUniversityExamOnlyAfterTheControllerPublishesItForEveryCollege() {
        Actor controller = person("CONTROLLER_OF_EXAMINATIONS", null), admin = person("COLLEGE_ADMIN", north), child = person("STUDENT_COLLEGE", north);
        UUID profile = student();
        TenantPrincipal login = signIn(child, profile);
        asApplication();
        as(controller);
        Map<String, Object> made = university.create(tenant, controller.principal(), exam(false, List.of(north, south), "PHY"));
        UUID examId = (UUID) made.get("universityExamId");
        UUID northCycle = (UUID) rows(made, "created").get(0).get("examCycleId"), southCycle = (UUID) rows(made, "created").get(1).get("examCycleId");
        UUID southPaper = (UUID) exams.schedules(tenant, controller.principal(), southCycle).get(0).get("exam_schedule_id");
        UUID northPaper = (UUID) exams.schedules(tenant, controller.principal(), northCycle).get(0).get("exam_schedule_id");

        as(child);
        assertThat(upcoming(login)).isEmpty();
        as(admin);
        denied(() -> university.publish(tenant, admin.principal(), examId));
        as(controller);
        assertThatThrownBy(() -> inSavepoint(() -> {
            exams.deleteSchedule(tenant, controller.principal(), southPaper, null);
            university.publish(tenant, controller.principal(), examId);
        })).isInstanceOf(BusinessRuleViolationException.class).hasMessageContaining("Add at least one paper for: South.");
        assertThat(statuses(examId)).containsExactly("DRAFT", "DRAFT");

        assertThat(university.publish(tenant, controller.principal(), examId)).containsEntry("status", "SCHEDULED").containsEntry("colleges", 2);
        assertThat(statuses(examId)).containsExactly("SCHEDULED", "SCHEDULED");
        refused("EXAM_UNIVERSITY_ALREADY_PUBLISHED", () -> university.publish(tenant, controller.principal(), examId));
        refused("EXAM_CYCLE_LOCKED", () -> university.delete(tenant, controller.principal(), examId));
        refused("EXAM_CYCLE_LOCKED", () -> exams.deleteSchedule(tenant, controller.principal(), northPaper, null));
        refused("EXAM_CYCLE_LOCKED", () -> exams.updateCycle(tenant, controller.principal(), northCycle,
                new ExaminationService.ExamCycleUpdateRequest("Later", null, today, today.plusDays(10), null)));
        assertThatThrownBy(() -> inSavepoint(() -> exams.schedule(tenant, controller.principal(), paper(northCycle))))
                .hasMessageContaining("university exam is published");

        as(child);
        assertThat(upcoming(login)).singleElement().satisfies(row -> assertThat(row).containsEntry("exam_name", "End exam"));
    }

    @Test
    void aUniversityCollegePublishesItsOwnExamAndTheStudentThenSeesIt() {
        Actor admin = person("COLLEGE_ADMIN", north), other = person("COLLEGE_ADMIN", south), child = person("STUDENT_COLLEGE", north);
        Actor registrar = person("REGISTRAR", null), teacher = person("PROFESSOR", north), clerk = person("EXAMINATION_CLERK", north);
        teaches(teacher, northPhysics, northSection);
        UUID profile = student();
        TenantPrincipal login = signIn(child, profile);
        asApplication();
        as(admin);
        UUID cycle = cycle(admin, "Internal one");
        refused("EXAM_TIMETABLE_EMPTY", () -> exams.publishCycle(tenant, admin.principal(), cycle));
        UUID paper = (UUID) exams.schedule(tenant, admin.principal(), paper(cycle)).get("exam_schedule_id");

        as(child);
        assertThat(upcoming(login)).isEmpty();
        as(other);
        // Another college's admin cannot even see the cycle: row security hides it.
        assertThatThrownBy(() -> inSavepoint(() -> exams.publishCycle(tenant, other.principal(), cycle)))
                .isInstanceOf(com.edu360.api.exception.ResourceNotFoundException.class);
        as(registrar);
        denied(() -> exams.publishCycle(tenant, registrar.principal(), cycle));

        as(clerk);
        // No savepoint: the refusal must come before anything is written, so the status read below proves it.
        assertThatThrownBy(() -> exams.publishCycle(tenant, clerk.principal(), cycle)).isInstanceOfSatisfying(BusinessRuleViolationException.class,
                refused -> assertThat(refused.getErrorCode()).isEqualTo("WRONG_PUBLISHER_FOR_MODE"));
        assertThat(jdbc.queryForObject("SELECT status FROM app.exam_cycle WHERE exam_cycle_id=?", String.class, cycle)).isEqualTo("DRAFT");

        as(admin);
        assertThat(exams.publishCycle(tenant, admin.principal(), cycle)).containsEntry("status", "SCHEDULED");
        refused("EXAM_CYCLE_ALREADY_PUBLISHED", () -> exams.publishCycle(tenant, admin.principal(), cycle));
        assertThatThrownBy(() -> inSavepoint(() -> exams.deleteCycle(tenant, admin.principal(), cycle, null))).hasMessageContaining("is published");
        refused("EXAM_CYCLE_LOCKED", () -> exams.deleteSchedule(tenant, admin.principal(), paper, null));
        refused("EXAM_CYCLE_LOCKED", () -> exams.schedule(tenant, admin.principal(), paper(cycle)));

        as(child);
        assertThat(upcoming(login)).singleElement().satisfies(row -> assertThat(row).containsEntry("exam_name", "Internal one"));
        // Marks and hall tickets work on a published cycle as they did on a draft.
        as(teacher);
        assertThat((BigDecimal) marks(teacher, paper, profile, "33", false).get("marks_obtained")).isEqualByComparingTo("33");
        as(admin);
        assertThat(exams.generateHallTickets(tenant, admin.principal(), cycle)).containsEntry("generated", 1);
    }

    @Test
    void aStandaloneCollegeKeepsItsApprovalAndCannotPublish() {
        standalone();
        var approvals = mock(com.edu360.api.approval.StandaloneCollegeApprovals.class);
        when(approvals.isStandaloneCollege(tenant)).thenReturn(true);
        exams.setStandaloneCollegeApprovals(approvals);
        Actor admin = person("COLLEGE_ADMIN", north);
        asApplication();
        as(admin);
        UUID cycle = cycle(admin, "Internal one");
        exams.schedule(tenant, admin.principal(), paper(cycle));
        refused("EXAM_PUBLISH_NEEDS_APPROVAL", () -> exams.publishCycle(tenant, admin.principal(), cycle));
        assertThat(exams.cycles(tenant, admin.principal(), north)).singleElement().satisfies(row -> assertThat(row).containsEntry("status", "DRAFT"));
    }

    /** Gives the student record a sign-in account that the student portal can find. */
    private TenantPrincipal signIn(Actor child, UUID profile) {
        jdbc.update("UPDATE app.user_account SET user_type='STUDENT' WHERE user_account_id=?", child.user());
        jdbc.update("UPDATE app.student_profile SET user_account_id=? WHERE student_profile_id=?", child.user(), profile);
        StudentProfile self = new StudentProfile();
        self.setTenantId(tenant);
        self.setStudentProfileId(profile);
        self.setInstitutionId(north);
        self.setUserAccountId(child.user());
        self.setStatus("ACTIVE");
        when(students.findByTenantIdAndUserAccountId(tenant, child.user())).thenReturn(java.util.Optional.of(self));
        return new TenantPrincipal(tenant, child.user(), UserType.STUDENT, "STUDENT_COLLEGE", false);
    }

    // ---------------------------------------------------------------- hall tickets made again

    @Test
    void generatingAgainReleasesAWithheldTicketThatNowPassesAndLeavesTheOthersAlone() {
        Actor admin = person("COLLEGE_ADMIN", north), principal = person("PRINCIPAL_COLLEGE", north);
        UUID clears = student(), stays = student(), overridden = student(), paid = student();
        feeAccount(paid);
        asApplication();
        as(admin);
        UUID cycle = cycle(admin, "Internal one");
        exams.updateHallTicketPolicy(tenant, admin.principal(), north, false, true);
        assertThat(exams.generateHallTickets(tenant, admin.principal(), cycle))
                .containsEntry("issued", 1).containsEntry("withheld", 3).containsEntry("released", 0);
        as(principal);
        exams.overrideHallTicket(tenant, principal.principal(), (UUID) ticket(cycle, overridden).get("hall_ticket_id"), "Family asked");

        jdbc.execute("RESET ROLE");
        feeAccount(clears);
        jdbc.update("UPDATE app.hall_ticket SET ineligible_reason='FEE_DUES' WHERE exam_cycle_id=? AND student_profile_id=?", cycle, stays);
        // An eligible ticket stays as it is, even when the student would fail the checks today.
        jdbc.update("DELETE FROM app.student_fee_account WHERE student_profile_id=?", paid);
        Map<String, Object> before = ticket(cycle, clears), overrideBefore = ticket(cycle, overridden), paidBefore = ticket(cycle, paid);
        asApplication();
        as(admin);
        assertThat(exams.generateHallTickets(tenant, admin.principal(), cycle))
                .containsEntry("issued", 0).containsEntry("withheld", 0).containsEntry("released", 1).containsEntry("stillWithheld", 1);

        assertThat(ticket(cycle, clears)).containsEntry("is_eligible", true).containsEntry("ineligible_reason", "ELIGIBLE")
                .containsEntry("ticket_number", before.get("ticket_number")).extractingByKey("issued_at").isNotNull();
        assertThat(ticket(cycle, stays)).containsEntry("is_eligible", false).containsEntry("ineligible_reason", "FEE_BALANCE_UNAVAILABLE")
                .containsEntry("issued_at", null);
        assertThat(ticket(cycle, overridden)).isEqualTo(overrideBefore);
        assertThat(ticket(cycle, paid)).isEqualTo(paidBefore);
        ArgumentCaptor<AuditEntry> entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).record(entry.capture());
        assertThat(entry.getValue().newValues()).containsEntry("released", 1);
        assertThat(exams.generateHallTickets(tenant, admin.principal(), cycle)).containsEntry("released", 0).containsEntry("stillWithheld", 1);
    }

    private List<Map<String, Object>> upcoming(TenantPrincipal login) {
        return portal.studentExams(tenant, new UsernamePasswordAuthenticationToken(login, null, List.of())).getBody();
    }

    private List<String> statuses(UUID examId) {
        return jdbc.queryForList("SELECT status FROM app.exam_cycle WHERE university_exam_id=?", String.class, examId);
    }

    private Map<String, Object> ticket(UUID cycle, UUID student) {
        return jdbc.queryForMap("SELECT hall_ticket_id,ticket_number,is_eligible,ineligible_reason,issued_at FROM app.hall_ticket WHERE exam_cycle_id=? AND student_profile_id=?", cycle, student);
    }

    private void feeAccount(UUID student) {
        jdbc.update("INSERT INTO app.student_fee_account(tenant_id,student_fee_account_id,student_profile_id,created_by,updated_by) VALUES (?,?,?,?,?)",
                tenant, UUID.randomUUID(), student, office, office);
    }

    // ---------------------------------------------------------------- short forms

    private static ExamRuleService.RuleRequest request(UUID institution, String name, String min, String max) {
        return new ExamRuleService.RuleRequest(institution, name, number(min), number(max), null, null);
    }

    private Map<String, Object> rule(Actor by, UUID institution, String name, String min, String max) {
        return rules.create(tenant, by.principal(), new ExamRuleService.RuleRequest(institution, name, number(min), number(max), scheme, today));
    }

    private void activeRule(Actor registrar, String min, String max) {
        as(registrar);
        Map<String, Object> rule = rule(registrar, null, "Main rule", min, max);
        rules.activate(tenant, registrar.principal(), (UUID) rule.get("id"), version(rule));
    }

    private Map<String, Object> pattern(Actor by, String name, ExamPatternService.ComponentRequest... parts) {
        return patterns.create(tenant, by.principal(), new ExamPatternService.CreateRequest(north, null, name, null, List.of(parts)));
    }

    private static ExamPatternService.ComponentRequest part(String name, boolean internal, String max, String pass) {
        return new ExamPatternService.ComponentRequest(name, internal, number(max), number(pass));
    }

    private UUID cycle(Actor by, String name) {
        return (UUID) exams.createCycle(tenant, by.principal(), new ExaminationService.ExamCycleRequest(north, year, northSemester, name, "INTERNAL", today, today.plusDays(10))).get("exam_cycle_id");
    }

    private ExaminationService.ExamScheduleRequest paper(UUID cycle) {
        return new ExaminationService.ExamScheduleRequest(cycle, northPhysics, today, LocalTime.of(9, 0), LocalTime.of(12, 0), new BigDecimal("50"), new BigDecimal("20"), null);
    }

    private Map<String, Object> marks(Actor by, UUID paper, UUID student, String total, boolean absent, ExaminationService.PartMark... parts) {
        return exams.enterMarks(tenant, by.principal(), new ExaminationService.MarksEntryRequest(paper, student, number(total), absent, null, List.of(parts)));
    }

    private static ExaminationService.PartMark mark(UUID part, String marks) { return new ExaminationService.PartMark(part, number(marks)); }

    private UniversityExamService.ExamRequest exam(boolean leaveOut, List<UUID> colleges, String... subjects) {
        List<UniversityExamService.PaperRequest> papers = new java.util.ArrayList<>();
        for (String subject : subjects) {
            papers.add(new UniversityExamService.PaperRequest(subject, today.plusDays(papers.size() + 1), LocalTime.of(9, 0), LocalTime.of(12, 0), new BigDecimal("100"), new BigDecimal("40")));
        }
        return new UniversityExamService.ExamRequest("End exam", today, today.plusDays(10), "bsc", 1, colleges, papers, leaveOut);
    }

    private static BigDecimal number(String value) { return value == null ? null : new BigDecimal(value); }
    private static String version(Map<String, Object> row) { return "\"" + row.get("version") + "\""; }
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Map<String, Object> answer, String name) { return (List<Map<String, Object>>) answer.get(name); }
    private static List<Map<String, Object>> items(Map<String, Object> answer) { return rows(answer, "items"); }
    @SuppressWarnings("unchecked")
    private static List<ExamPatternService.Part> parts(Map<String, Object> pattern) { return (List<ExamPatternService.Part>) pattern.get("components"); }

    private static Map<?, ?> sheetParts(Map<String, Object> sheet, UUID student) {
        return (Map<?, ?>) rows(sheet, "students").stream().filter(row -> student.equals(row.get("student_profile_id"))).findFirst().orElseThrow().get("parts");
    }

    private void refused(String code, Runnable call) {
        assertThatThrownBy(() -> inSavepoint(call)).isInstanceOfSatisfying(BusinessRuleViolationException.class,
                refused -> assertThat(refused.getErrorCode()).as(refused.getMessage()).isEqualTo(code));
    }

    private void denied(Runnable call) { assertThatThrownBy(() -> inSavepoint(call)).isInstanceOf(UnauthorizedException.class); }

    private void inSavepoint(Runnable call) {
        jdbc.execute("SAVEPOINT refused");
        try { call.run(); } finally { jdbc.execute("ROLLBACK TO SAVEPOINT refused"); }
    }

    // ---------------------------------------------------------------- who is signed in

    private void as(Actor who) {
        String scope = who.scope() == ScopeType.TENANT ? "ALL" : "LIST";
        TenantContext.set(tenant, IsolationMode.SHARED, null, scope, who.institution() == null ? Set.of() : Set.of(who.institution()), who.role(), who.scope(), who.assignment(), false);
        gucs(scope, who.institution() == null ? "" : who.institution().toString());
    }

    private void gucs(String scope, String institutions) {
        jdbc.queryForList("SELECT set_config('app.tenant_id',?,true),set_config('app.institution_scope',?,true),set_config('app.institution_ids',?,true)",
                tenant.toString(), scope, institutions);
    }

    private void asApplication() {
        jdbc.execute("SET LOCAL ROLE edu_app");
        assertThat(jdbc.queryForObject("SELECT current_user::text", String.class)).isEqualTo("edu_app");
    }

    /** A staff member with one role; a null institution means the role is held for the whole tenant. */
    private Actor person(String role, UUID institution) {
        UUID user = UUID.randomUUID(), assignment = UUID.randomUUID(), staffAssignment = null;
        ScopeType scope = institution == null ? ScopeType.TENANT : ScopeType.INSTITUTION;
        jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,'STAFF',?,?,'ACTIVE',?,?)",
                tenant, user, role, user + "@example.test", office, office);
        jdbc.update("INSERT INTO app.user_role_assignment(tenant_id,user_role_assignment_id,user_account_id,role_definition_id,scope_type,institution_id,effective_from,created_by,updated_by) VALUES (?,?,?,?,?,?,now()-interval '1 day',?,?)",
                tenant, assignment, user, role(role), scope.name(), institution, office, office);
        if (institution != null) {
            UUID profile = UUID.randomUUID();
            staffAssignment = UUID.randomUUID();
            jdbc.update("INSERT INTO app.staff_profile(tenant_id,staff_profile_id,user_account_id,staff_code,full_name,created_by,updated_by) VALUES (?,?,?,?,?,?,?)",
                    tenant, profile, user, "T-" + ++number, role, office, office);
            jdbc.update("INSERT INTO app.staff_assignment(tenant_id,staff_assignment_id,staff_profile_id,institution_id,designation,effective_from,created_by,updated_by) VALUES (?,?,?,?,'Staff',?,?,?)",
                    tenant, staffAssignment, profile, institution, today.minusMonths(6), office, office);
        }
        return new Actor(user, new TenantPrincipal(tenant, user, UserType.STAFF, role, false), role, assignment, scope, institution, staffAssignment);
    }

    private UUID role(String code) {
        List<UUID> known = jdbc.queryForList("SELECT role_definition_id FROM app.role_definition WHERE tenant_id=? AND role_code=?", UUID.class, tenant, code);
        if (!known.isEmpty()) return known.get(0);
        UUID id = UUID.randomUUID();
        assertThat(jdbc.update("""
            INSERT INTO app.role_definition(tenant_id,role_definition_id,role_code,role_name,role_origin,role_level,base_standard_role,status,created_by,updated_by)
            SELECT ?,?,role_code,role_name,'STANDARD',role_level,role_code,'ACTIVE',?,? FROM ref.standard_role WHERE role_code=?
            """, tenant, id, office, office, code)).as("role " + code).isEqualTo(1);
        jdbc.update("INSERT INTO app.role_action(tenant_id,role_action_id,role_definition_id,action_code,created_by,updated_by) SELECT DISTINCT ?::uuid,gen_random_uuid(),?::uuid,action_code,?::uuid,?::uuid FROM (SELECT DISTINCT action_code FROM ref.standard_role_action WHERE role_code=?) granted",
                tenant, id, office, office, code);
        return id;
    }

    // ---------------------------------------------------------------- data

    private void seed() {
        gucs("ALL", "");
        jdbc.update("INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES (?,'UNIVERSITY_GROUP')", tenant);
        jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,'STAFF','Office',?,'ACTIVE',?,?)",
                tenant, office, office + "@example.test", office, office);
        year = UUID.randomUUID();
        jdbc.update("INSERT INTO app.academic_session(tenant_id,academic_session_id,session_label,start_date,end_date,academic_year,status,created_by,updated_by) VALUES (?,?,'This year',?,?,?,'ACTIVE',?,?)",
                tenant, year, today.minusMonths(3), today.plusMonths(8), today.getYear(), office, office);
        scheme = UUID.randomUUID();
        jdbc.update("INSERT INTO app.grading_scheme_version(tenant_id,grading_scheme_version_id,scheme_name,version_no,status,effective_from,created_by,updated_by) VALUES (?,?,'Ten point',1,'ACTIVE',?,?,?)",
                tenant, scheme, today.minusMonths(3), office, office);
        college(north, "North", false, "PHY", "CHE");
        college(south, "South", false, "PHY");
        college(outside, "Outside", true, "PHY");
    }

    /** The same data as a standalone college: one institution, no university above it. */
    private void standalone() {
        jdbc.update("UPDATE app.tenant_local SET tenant_type='STANDALONE_COLLEGE' WHERE tenant_id=?", tenant);
        jdbc.update("UPDATE app.institution SET status='ARCHIVED' WHERE tenant_id=? AND institution_id<>?", tenant, north);
    }

    private void college(UUID id, String name, boolean external, String... subjects) {
        jdbc.update("INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,external_university_mode,status,created_by,updated_by) VALUES (?,?,'COLLEGE',?,?,?,'DRAFT',?,?)",
                tenant, id, name.toUpperCase(), name, external, office, office);
        UUID department = UUID.randomUUID(), program = UUID.randomUUID(), programYear = UUID.randomUUID(), semester = UUID.randomUUID();
        jdbc.update("INSERT INTO app.department(tenant_id,department_id,institution_id,department_code,department_name,created_by,updated_by) VALUES (?,?,?,'SCI','Science',?,?)", tenant, department, id, office, office);
        jdbc.update("INSERT INTO app.program(tenant_id,program_id,institution_id,department_id,program_code,program_name,duration_years,created_by,updated_by) VALUES (?,?,?,?,'BSC','BSc',3,?,?)", tenant, program, id, department, office, office);
        jdbc.update("INSERT INTO app.program_year(tenant_id,program_year_id,institution_id,program_id,year_number,label,created_by,updated_by) VALUES (?,?,?,?,1,'Year 1',?,?)", tenant, programYear, id, program, office, office);
        jdbc.update("INSERT INTO app.semester(tenant_id,semester_id,institution_id,program_year_id,semester_number,label,created_by,updated_by) VALUES (?,?,?,?,1,'Semester 1',?,?)", tenant, semester, id, programYear, office, office);
        for (String code : subjects) {
            UUID subject = UUID.randomUUID(), offering = UUID.randomUUID();
            jdbc.update("INSERT INTO app.subject(tenant_id,subject_id,institution_id,subject_code,subject_name,created_by,updated_by) VALUES (?,?,?,?,?,?,?)", tenant, subject, id, code, "Subject " + code, office, office);
            jdbc.update("INSERT INTO app.course_offering(tenant_id,course_offering_id,institution_id,academic_session_id,semester_id,subject_id,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)", tenant, offering, id, year, semester, subject, office, office);
            if (id.equals(north) && code.equals("PHY")) northPhysics = offering;
        }
        if (!id.equals(north)) return;
        northSemester = semester;
        northSection = UUID.randomUUID();
        jdbc.update("INSERT INTO app.section(tenant_id,section_id,institution_id,academic_session_id,semester_id,section_name,created_by,updated_by) VALUES (?,?,?,?,?,'A',?,?)", tenant, northSection, id, year, semester, office, office);
    }

    private void teaches(Actor who, UUID offering, UUID section) {
        jdbc.update("INSERT INTO app.subject_allocation(tenant_id,subject_allocation_id,institution_id,course_offering_id,section_id,staff_assignment_id,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)",
                tenant, UUID.randomUUID(), north, offering, section, who.staffAssignment(), office, office);
    }

    private UUID student() {
        UUID profile = UUID.randomUUID();
        jdbc.update("INSERT INTO app.student_profile(tenant_id,student_profile_id,institution_id,student_code,full_name,created_by,updated_by) VALUES (?,?,?,?,'Student',?,?)", tenant, profile, north, "S-" + ++number, office, office);
        jdbc.update("INSERT INTO app.student_enrollment(tenant_id,enrollment_id,student_profile_id,institution_id,academic_session_id,section_id,started_on,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?)",
                tenant, UUID.randomUUID(), profile, north, year, northSection, today.minusMonths(2), office, office);
        return profile;
    }

    // ---------------------------------------------------------------- JPA repositories, answered from the same transaction

    private PermissionEvaluatorService evaluator() {
        ActionCatalogRepository actions = mock(ActionCatalogRepository.class);
        when(actions.findById(anyString())).thenAnswer(c -> jdbc.query("SELECT is_approval_action FROM ref.action_catalog WHERE action_code=?", (rs, n) -> {
            ActionCatalog action = mock(ActionCatalog.class);
            when(action.isApprovalAction()).thenReturn(rs.getBoolean(1));
            return action;
        }, (Object) c.getArgument(0)).stream().findFirst());
        UserRoleAssignmentRepository held = mock(UserRoleAssignmentRepository.class);
        when(held.findByIdTenantIdAndUserAccountIdAndScopeTypeAndInstitutionIdAndDepartmentIdAndStatus(any(), any(), any(), any(), any(), any())).thenAnswer(c ->
                assignments(c.getArgument(1)).stream().filter(a -> a.getScopeType() == c.getArgument(2)
                        && java.util.Objects.equals(a.getInstitutionId(), c.getArgument(3)) && java.util.Objects.equals(a.getDepartmentId(), c.getArgument(4))).toList());
        when(held.findAllByIdTenantIdAndUserAccountIdAndStatusOrderByEffectiveFromAsc(any(), any(), any())).thenAnswer(c -> assignments(c.getArgument(1)));
        RoleActionRepository grants = mock(RoleActionRepository.class);
        when(grants.existsByIdTenantIdAndRoleDefinitionIdAndActionCode(any(), any(), anyString())).thenAnswer(c -> jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM app.role_action WHERE tenant_id=? AND role_definition_id=? AND action_code=?)", Boolean.class,
                c.getArgument(0), c.getArgument(1), c.getArgument(2)));
        RoleDefinitionRepository roles = mock(RoleDefinitionRepository.class);
        when(roles.findById(any())).thenAnswer(c -> {
            RoleDefinitionId id = c.getArgument(0);
            return jdbc.query("SELECT role_code FROM app.role_definition WHERE tenant_id=? AND role_definition_id=?", (rs, n) -> RoleDefinition.builder().id(id)
                    .roleCode(rs.getString(1)).roleOrigin(RoleOrigin.STANDARD).baseStandardRole(rs.getString(1)).status(RoleDefinitionStatus.ACTIVE).build(),
                    id.getTenantId(), id.getRoleDefinitionId()).stream().findFirst();
        });
        return new PermissionEvaluatorService(actions, held, grants, roles, null);
    }

    private List<UserRoleAssignment> assignments(UUID user) {
        return jdbc.query("SELECT user_role_assignment_id,role_definition_id,scope_type,institution_id,department_id FROM app.user_role_assignment WHERE tenant_id=? AND user_account_id=? AND status='ACTIVE'",
                (rs, n) -> UserRoleAssignment.builder().id(new UserRoleAssignmentId(tenant, rs.getObject(1, UUID.class))).userAccountId(user)
                        .roleDefinitionId(rs.getObject(2, UUID.class)).scopeType(ScopeType.valueOf(rs.getString(3))).institutionId(rs.getObject(4, UUID.class))
                        .departmentId(rs.getObject(5, UUID.class)).effectiveFrom(Instant.now().minusSeconds(60)).status(AssignmentStatus.ACTIVE).build(), tenant, user);
    }
}
