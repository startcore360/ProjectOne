package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.academic.calculator.AttendancePercentageCalculator;
import com.edu360.api.academic.meeting.PretendMeetingProvider;
import com.edu360.api.academic.service.AttendanceRulesService;
import com.edu360.api.academic.service.AttendanceService;
import com.edu360.api.academic.service.AttendanceService.AttendanceItem;
import com.edu360.api.academic.service.SubstituteCovers;
import com.edu360.api.academic.service.OnlinePeriodService;
import com.edu360.api.academic.service.SubstituteService;
import com.edu360.api.academic.service.TimetableService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserType;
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
import com.edu360.api.selfservice.StaffLeaveReadPort;
import com.edu360.api.student.TeacherSectionAccess;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * Attendance percentage, rules and substitute teachers on a real Postgres (migration 175). The data is written by the
 * login user; every service call then runs as the application role edu_app with row security on, with the grants that
 * the reference data gives each role. All of it is one transaction that is rolled back.
 * Run: set EDU360_T10_JDBC_URL, _USER and _PASSWORD (a superuser of a database with all migrations), then
 * mvnw -Dtest=AttendanceFeaturesIT test
 */
@EnabledIfEnvironmentVariable(named = "EDU360_T10_JDBC_URL", matches = ".+")
class AttendanceFeaturesIT {
    private final UUID tenant = UUID.randomUUID(), office = UUID.randomUUID();
    private final UUID college = UUID.randomUUID(), school = UUID.randomUUID();
    private final UUID science = UUID.randomUUID(), arts = UUID.randomUUID();
    private final InAppNotifier notifier = mock(InAppNotifier.class);
    private final StaffLeaveReadPort leave = mock(StaffLeaveReadPort.class);
    private Connection connection;
    private JdbcTemplate jdbc;
    private LocalDate today;
    private AttendanceRulesService rules;
    private AttendanceService attendance;
    private SubstituteService substitutes;
    private TimetableService timetable;
    private OnlinePeriodService online;
    private ExaminationService exams;
    private int number;
    private UUID year, scienceSection, artsSection, classA, classB, physics, history, maths;

    private record Actor(UUID user, TenantPrincipal principal, String role, UUID assignment, ScopeType scope, UUID institution, UUID department, UUID staff, UUID profile) {}

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection(System.getenv("EDU360_T10_JDBC_URL"),
                System.getenv("EDU360_T10_JDBC_USER"), System.getenv("EDU360_T10_JDBC_PASSWORD"));
        connection.setAutoCommit(false);
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        today = jdbc.queryForObject("SELECT CURRENT_DATE", LocalDate.class);
        PermissionEvaluatorService permissions = evaluator();
        SubstituteCovers covers = new SubstituteCovers(jdbc);
        rules = new AttendanceRulesService(jdbc, permissions);
        attendance = new AttendanceService(jdbc, permissions, new AttendancePercentageCalculator(jdbc));
        attendance.setTeacherAccess(new TeacherSectionAccess(jdbc));
        attendance.setCovers(covers);
        timetable = new TimetableService(jdbc, permissions);
        timetable.setCovers(covers);
        online = new OnlinePeriodService(jdbc, timetable, covers);
        substitutes = new SubstituteService(jdbc, permissions);
        substitutes.setInAppNotifier(notifier);
        substitutes.setLeaveReadPort(leave);
        exams = new ExaminationService(jdbc, permissions);
        seed();
    }

    @AfterEach
    void undoEverything() throws Exception {
        TenantContext.clear();
        connection.rollback();
        connection.close();
    }

    // ---------------------------------------------------------------- percentage and hall tickets

    @Test
    void noStudentWhoGetsAHallTicketTodayLosesItAndNobodyIsHeldForClassesThatWereNotHeld() throws Exception {
        Actor teacher = person("CLASS_TEACHER", school, null), admin = person("SCHOOL_ADMIN", school, null);
        UUID none = student(classB, school, 60), present = student(classA, school, 60), absent = student(classA, school, 60), late = student(classA, school, 3);
        UUID unsent = student(classB, school, 60);
        register(classA, teacher, 10, true, Map.of(present, "PRESENT", absent, "ABSENT"));
        register(classA, teacher, 9, true, Map.of(present, "PRESENT", absent, "ABSENT"));
        register(classB, teacher, 2, false, Map.of(unsent, "PRESENT"));
        jdbc.update("INSERT INTO app.hall_ticket_check_policy(tenant_id,hall_ticket_check_policy_id,institution_id,attendance_check_enabled,fee_check_enabled,created_by,updated_by) VALUES (?,?,?,true,false,?,?)",
                tenant, UUID.randomUUID(), school, office, office);
        List<UUID> all = List.of(none, present, absent, late, unsent);

        for (String minimum : List.of("75", "0")) {
            jdbc.update("UPDATE app.attendance_threshold_policy SET minimum_attendance_percentage=? WHERE tenant_id=? AND institution_id=?", new BigDecimal(minimum), tenant, school);
            jdbc.execute("SAVEPOINT rules_before_175");
            before175();
            Map<UUID, String> before = tickets(admin, all);
            jdbc.execute("ROLLBACK TO SAVEPOINT rules_before_175");
            Map<UUID, String> after = tickets(admin, all);
            jdbc.execute("ROLLBACK TO SAVEPOINT rules_before_175");
            for (UUID student : all) {
                if ("ELIGIBLE".equals(before.get(student))) assertThat(after.get(student)).as("minimum " + minimum).isEqualTo("ELIGIBLE");
            }
            boolean strict = minimum.equals("75");
            assertThat(before.get(none)).isEqualTo(strict ? "ATTENDANCE_SHORTAGE" : "ELIGIBLE");
            assertThat(before.get(late)).isEqualTo(strict ? "ATTENDANCE_SHORTAGE" : "ELIGIBLE");
            assertThat(after).containsEntry(none, "ELIGIBLE").containsEntry(late, "ELIGIBLE").containsEntry(unsent, "ELIGIBLE")
                    .containsEntry(present, "ELIGIBLE").containsEntry(absent, strict ? "ATTENDANCE_SHORTAGE" : "ELIGIBLE");
        }
        jdbc.update("UPDATE app.attendance_threshold_policy SET minimum_attendance_percentage=75 WHERE tenant_id=? AND institution_id=?", tenant, school);
        asApplication();
        as(admin);
        assertThat(attendance.percentage(tenant, admin.principal(), school, enrollment(none))).containsEntry("standard_percentage", null).containsEntry("total_valid_sessions", 0L);
        assertThat(attendance.shortage(tenant, admin.principal(), school, null, null)).hasSize(1);
        assertThat(attendance.shortageCsv(tenant, admin.principal(), school, null, null)).doesNotContain("null");
    }

    // ---------------------------------------------------------------- rules

    @Test
    void aLaterMinimumDoesNotSwitchOffTodaysAndCanBeTakenBack() {
        Actor university = person("UNIVERSITY_ADMIN", null, null), admin = person("COLLEGE_ADMIN", college, null);
        asApplication();
        for (Actor actor : List.of(university, admin)) {
            as(actor);
            assertThat(current(actor, null)).isEqualByComparingTo("75");
            UUID later = (UUID) rules.setMinimum(tenant, actor.principal(), college, null, new BigDecimal("80"), today.plusDays(10)).get("attendance_threshold_policy_id");
            assertThat(current(actor, null)).isEqualByComparingTo("75");
            assertThat(minimums(actor)).extracting(row -> row.get("to")).containsExactly(today.plusDays(9), null);
            rules.setMinimum(tenant, actor.principal(), college, null, new BigDecimal("70.5"), null);
            assertThat(current(actor, null)).isEqualByComparingTo("70.5");
            assertThat(minimums(actor)).hasSize(2);
            rules.setMinimum(tenant, actor.principal(), college, null, new BigDecimal("78"), today.plusDays(5));
            assertThat(minimums(actor)).extracting(row -> row.get("to")).containsExactly(today.plusDays(4), today.plusDays(9), null);
            rules.removeMinimum(tenant, actor.principal(), college, (UUID) minimums(actor).get(1).get("id"));
            rules.removeMinimum(tenant, actor.principal(), college, later);
            assertThat(minimums(actor)).singleElement().satisfies(row -> assertThat(row.get("to")).isNull());
            refused("ATTENDANCE_RULE_REQUIRED", () -> rules.removeMinimum(tenant, actor.principal(), college, (UUID) minimums(actor).get(0).get("id")));
            refused("ATTENDANCE_RULE_DATE_PAST", () -> rules.setMinimum(tenant, actor.principal(), college, null, BigDecimal.TEN, today.minusDays(1)));
            refused("VALIDATION_FAILED", () -> rules.setMinimum(tenant, actor.principal(), college, null, new BigDecimal("100.5"), null));
            rules.setMinimum(tenant, actor.principal(), college, null, new BigDecimal("75"), null);
        }
    }

    @Test
    void aDepartmentHasItsOwnMinimumUntilItIsRemovedAndOnlyTheAdminsSetRules() {
        Actor admin = person("COLLEGE_ADMIN", college, null), schoolAdmin = person("SCHOOL_ADMIN", school, null);
        Actor hod = person("HEAD_OF_DEPARTMENT", college, science), principal = person("PRINCIPAL_COLLEGE", college, null), teacher = person("SUBJECT_TEACHER", school, null);
        UUID learner = student(scienceSection, college, 60);
        asApplication();
        as(admin);
        rules.setMinimum(tenant, admin.principal(), college, science, new BigDecimal("60"), null);
        assertThat(attendance.eligibility(tenant, admin.principal(), college, enrollment(learner))).containsEntry("threshold_scope", "DEPARTMENT");
        rules.removeMinimum(tenant, admin.principal(), college, (UUID) minimums(admin).get(1).get("id"));
        assertThat(attendance.eligibility(tenant, admin.principal(), college, enrollment(learner))).containsEntry("threshold_scope", "INSTITUTION");
        assertThatThrownBy(() -> inSavepoint(() -> rules.setMinimum(tenant, admin.principal(), college, UUID.randomUUID(), BigDecimal.TEN, null))).isInstanceOf(ResourceNotFoundException.class);
        denied(() -> rules.rules(tenant, admin.principal(), school));
        refused("ATTENDANCE_PATTERN_SCHOOL_ONLY", () -> rules.setPattern(tenant, admin.principal(), college, "FULL_DAY"));
        as(schoolAdmin);
        assertThat(rules.rules(tenant, schoolAdmin.principal(), school)).containsEntry("markingPattern", "TEACHER_CHOICE");
        for (Actor other : List.of(hod, principal, teacher)) {
            as(other);
            denied(() -> rules.rules(tenant, other.principal(), other.institution()));
            denied(() -> rules.setMinimum(tenant, other.principal(), other.institution(), null, BigDecimal.TEN, null));
        }
    }

    @Test
    void theMarkingPatternOfTheSchoolDecidesWhichRegistersCanBeOpened() {
        Actor admin = person("SCHOOL_ADMIN", school, null), teacher = person("CLASS_TEACHER", school, null);
        classTeacher(classA, teacher);
        UUID learner = student(classA, school, 60);
        asApplication();
        as(admin);
        rules.setPattern(tenant, admin.principal(), school, "TWICE_DAILY");
        as(teacher);
        assertThat(rules.pattern(tenant, teacher.principal(), school)).containsEntry("markingPattern", "TWICE_DAILY");
        refused("ATTENDANCE_PATTERN_TWICE_DAILY", () -> open(teacher, school, classA, null, null, today, "DAILY", learner));
        assertThat(open(teacher, school, classA, null, null, today, "SCHOOL_FIRST_HALF", learner)).containsEntry("held_status", "HELD");
        as(admin);
        rules.setPattern(tenant, admin.principal(), school, "FULL_DAY");
        as(teacher);
        refused("ATTENDANCE_PATTERN_FULL_DAY", () -> open(teacher, school, classA, null, null, today, "SCHOOL_SECOND_HALF", learner));
        as(admin);
        rules.setPattern(tenant, admin.principal(), school, "TEACHER_CHOICE");
        refused("VALIDATION_FAILED", () -> rules.setPattern(tenant, admin.principal(), school, "HOURLY"));
        as(teacher);
        assertThat(open(teacher, school, classA, null, null, today, "SCHOOL_SECOND_HALF", learner)).containsEntry("held_status", "HELD");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app.setting_value WHERE tenant_id=? AND setting_key='attendance.school_marking_pattern' AND status='ACTIVE'", Integer.class, tenant)).isEqualTo(1);
    }

    // ---------------------------------------------------------------- substitutes

    @Test
    void aSubstituteTakesOneSubjectOnTheChosenDaysOnly() {
        Actor hod = person("HEAD_OF_DEPARTMENT", college, science), original = person("PROFESSOR", college, science), other = person("ASSISTANT_PROFESSOR", college, arts);
        UUID allocation = teaches(original, physics, scienceSection), slot = period(allocation, scienceSection, today, 1);
        UUID learner = student(scienceSection, college, 60);
        asApplication();
        as(other);
        denied(() -> attendance.roster(tenant, other.principal(), college, scienceSection, today));
        as(hod);
        assertThat(rows(substitutes.targets(tenant, hod.principal(), college), "subjects")).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("id", allocation).containsEntry("teacherName", original.principal().displayName()));
        assertThat(substitutes.teachers(tenant, hod.principal(), college, allocation, null, today, today)).extracting(row -> row.get("staffAssignmentId")).contains(other.staff()).doesNotContain(original.staff());
        UUID cover = assign(hod, college, allocation, null, other, today, today);
        verify(notifier).notify(eq(tenant), eq(other.user()), eq(college), eq("SUBSTITUTE_ASSIGNED"), anyString(), contains("Subject PHY"), anyString(), eq(cover), eq(hod.user()), anyString(), anyString());
        verify(notifier).notify(eq(tenant), eq(original.user()), eq(college), eq("SUBSTITUTE_ASSIGNED"), anyString(), anyString(), anyString(), eq(cover), eq(hod.user()), anyString(), anyString());
        assertThat(substitutes.list(tenant, hod.principal(), college, false)).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("state", "ACTIVE").containsEntry("kind", "SUBJECT").containsEntry("subjectName", "Subject PHY"));

        as(other);
        assertThat(attendance.roster(tenant, other.principal(), college, scienceSection, today)).hasSize(1);
        denied(() -> attendance.roster(tenant, other.principal(), college, scienceSection, today.minusDays(7)));
        assertThat(timetable.listFiltered(tenant, other.principal(), college, scienceSection, null, null, null, null, today, null)).extracting(row -> row.get("timetable_slot_id")).containsExactly(slot);
        assertThat(timetable.listFiltered(tenant, other.principal(), college, scienceSection, null, null, null, null, today, null)).hasSize(1);
        Map<String, Object> register = open(other, college, scienceSection, slot, allocation, today, "PERIOD", learner);
        assertThat(jdbc.queryForMap("SELECT marked_as,substitute_assignment_id FROM app.attendance_session WHERE tenant_id=? AND attendance_session_id=?", tenant, register.get("attendance_session_id")))
                .containsEntry("marked_as", "SUBSTITUTE").containsEntry("substitute_assignment_id", cover);
        denied(() -> openAsAssigned(other, slot, allocation, today.minusDays(7)));
    }

    @Test
    void theClassTeachersRegisterCanBeCoveredAndEndingStopsNewRegistersOnly() {
        Actor principal = person("SCHOOL_PRINCIPAL", school, null), original = person("CLASS_TEACHER", school, null), other = person("SUBJECT_TEACHER", school, null);
        classTeacher(classA, original);
        UUID learner = student(classA, school, 60);
        asApplication();
        as(principal);
        assertThat(rows(substitutes.targets(tenant, principal.principal(), school), "registers")).extracting(row -> row.get("id")).containsExactly(classA);
        refused("SUBSTITUTE_NO_TEACHER", () -> assign(principal, school, null, classB, other, today, today));
        UUID cover = assign(principal, school, null, classA, other, today, today.plusDays(3));
        refused("SUBSTITUTE_ALREADY_SET", () -> assign(principal, school, null, classA, other, today.plusDays(3), today.plusDays(4)));
        as(other);
        Map<String, Object> draft = attendance.createSession(tenant, other.principal(), school, classA, null, null, null, today, "SCHOOL_FIRST_HALF", false, List.of());
        UUID session = (UUID) draft.get("attendance_session_id");
        as(principal);
        substitutes.end(tenant, principal.principal(), cover);
        refused("SUBSTITUTE_ALREADY_ENDED", () -> substitutes.end(tenant, principal.principal(), cover));
        verify(notifier).notify(eq(tenant), eq(other.user()), eq(school), eq("SUBSTITUTE_ENDED"), anyString(), anyString(), anyString(), eq(cover), eq(principal.user()), anyString(), anyString());
        assertThat(substitutes.list(tenant, principal.principal(), school, false)).isEmpty();
        assertThat(substitutes.list(tenant, principal.principal(), school, true)).singleElement().satisfies(row -> assertThat(row).containsEntry("state", "ENDED"));
        as(other);
        attendance.recordEntries(tenant, other.principal(), school, session, List.of(new AttendanceItem(enrollment(learner), "PRESENT")));
        assertThat(attendance.submitSession(tenant, other.principal(), school, session).get("submitted_at")).isNotNull();
        dbRefused("ATTENDANCE_SCHOOL_HALF_SCOPE_INVALID", () -> open(other, school, classA, null, null, today, "SCHOOL_SECOND_HALF", learner));
        as(principal);
        assertThat(assign(principal, school, null, classA, other, today, today)).isNotNull();
    }

    @Test
    void aBusyAwayOrWrongTeacherIsRefusedAndOnlyTheNamedRolesMaySetSubstitutes() {
        Actor admin = person("COLLEGE_ADMIN", college, null), hod = person("HEAD_OF_DEPARTMENT", college, science), artsHod = person("HEAD_OF_DEPARTMENT", college, arts);
        Actor principal = person("PRINCIPAL_COLLEGE", college, null), schoolPrincipal = person("SCHOOL_PRINCIPAL", school, null), schoolAdmin = person("SCHOOL_ADMIN", school, null);
        Actor original = person("PROFESSOR", college, science), busy = person("ASSISTANT_PROFESSOR", college, arts), free = person("ASSOCIATE_PROFESSOR", college, science);
        Actor clerk = person("COLLEGE_ACCOUNTANT", college, null), coordinator = person("DEPARTMENT_COORDINATOR", college, science), schoolTeacher = person("SUBJECT_TEACHER", school, null);
        UUID allocation = teaches(original, physics, scienceSection), busyAllocation = teaches(busy, history, artsSection);
        period(allocation, scienceSection, today, 1);
        period(busyAllocation, artsSection, today, 1);
        asApplication();
        as(hod);
        refused("SUBSTITUTE_TEACHER_BUSY", () -> assign(hod, college, allocation, null, busy, today, today));
        assertThat(substitutes.teachers(tenant, hod.principal(), college, allocation, null, today, today)).filteredOn(row -> busy.staff().equals(row.get("staffAssignmentId")))
                .singleElement().satisfies(row -> assertThat(row).containsEntry("free", false).extractingByKey("reason").asString().contains("in period 1"));
        refused("SUBSTITUTE_IS_ORIGINAL_TEACHER", () -> assign(hod, college, allocation, null, original, today, today));
        refused("SUBSTITUTE_TEACHER_NOT_ACTIVE", () -> assign(hod, college, allocation, null, clerk, today, today));
        refused("SUBSTITUTE_TEACHER_NOT_ACTIVE", () -> assign(hod, college, allocation, null, schoolTeacher, today, today));
        refused("SUBSTITUTE_NO_PERIOD", () -> assign(hod, college, allocation, null, free, today.plusDays(1), today.plusDays(2)));
        refused("SUBSTITUTE_DATE_PAST", () -> assign(hod, college, allocation, null, free, today.minusDays(1), today));
        refused("SUBSTITUTE_OUTSIDE_SCHOOL_YEAR", () -> assign(hod, college, allocation, null, free, today, today.plusYears(2)));
        refused("VALIDATION_FAILED", () -> assign(hod, college, allocation, null, free, today, today.minusDays(1)));
        refused("VALIDATION_FAILED", () -> assign(hod, college, allocation, scienceSection, free, today, today));
        when(leave.approvedLeavePeriods(any(), any(), any(), any())).thenReturn(List.of(new StaffLeaveReadPort.ApprovedLeavePeriod(free.profile(), today, today)));
        refused("SUBSTITUTE_ON_LEAVE", () -> assign(hod, college, allocation, null, free, today, today));
        when(leave.approvedLeavePeriods(any(), any(), any(), any())).thenReturn(List.of());

        // The history period is covered by somebody else today, so its own teacher is free.
        as(artsHod);
        UUID artsCover = assign(artsHod, college, busyAllocation, null, free, today, today);
        denied(() -> assign(artsHod, college, allocation, null, busy, today, today));
        as(hod);
        denied(() -> substitutes.end(tenant, hod.principal(), artsCover));
        assertThat(substitutes.list(tenant, hod.principal(), college, false)).isEmpty();
        refused("SUBSTITUTE_TEACHER_BUSY", () -> assign(hod, college, allocation, null, free, today, today));
        assertThat(assign(hod, college, allocation, null, busy, today, today)).isNotNull();

        for (Actor allowed : List.of(admin, principal)) {
            as(allowed);
            assertThat(substitutes.list(tenant, allowed.principal(), college, false)).hasSize(2);
            denied(() -> substitutes.list(tenant, allowed.principal(), school, false));
        }
        for (Actor allowed : List.of(schoolPrincipal, schoolAdmin)) {
            as(allowed);
            assertThat(substitutes.list(tenant, allowed.principal(), school, false)).isEmpty();
        }
        for (Actor other : List.of(original, clerk, coordinator)) {
            as(other);
            denied(() -> substitutes.list(tenant, other.principal(), college, false));
            denied(() -> assign(other, college, allocation, null, free, today, today));
        }
    }

    @Test
    void cancellingTheLeaveEndsItsSubstitutesThatAreNotOver() {
        Actor admin = person("SCHOOL_ADMIN", school, null), original = person("CLASS_TEACHER", school, null), other = person("SUBJECT_TEACHER", school, null);
        classTeacher(classA, original);
        UUID allocation = teaches(original, maths, classA);
        period(allocation, classA, today, 1);
        UUID request = approvedLeave(original, today, today.plusDays(2));
        asApplication();
        as(admin);
        assign(admin, school, allocation, null, other, today, today.plusDays(2));
        assign(admin, school, null, classA, other, today, today.plusDays(1));
        assertThat(substitutes.list(tenant, admin.principal(), school, false)).allSatisfy(row -> assertThat(row).containsEntry("forLeave", true)).hasSize(2);
        assertThat(substitutes.endForLeave(tenant, UUID.randomUUID(), admin.user())).isZero();
        assertThat(substitutes.endForLeave(tenant, request, admin.user())).isEqualTo(2);
        assertThat(substitutes.endForLeave(tenant, request, admin.user())).isZero();
        assertThat(substitutes.list(tenant, admin.principal(), school, false)).isEmpty();
        UUID longer = assign(admin, school, null, classA, other, today, today.plusDays(9));
        assertThat(jdbc.queryForMap("SELECT leave_request_id FROM app.substitute_assignment WHERE substitute_assignment_id=?", longer)).containsEntry("leave_request_id", null);
    }

    @Test
    void theDailyTeacherActivityFollowsTheSubstituteUntilTheCoverEnded() {
        org.junit.jupiter.api.Assumptions.assumeTrue(jdbc.queryForObject("SELECT to_regclass('app.engagement_daily_activity') IS NOT NULL", Boolean.class), "This database was built without sql/111");
        Actor admin = person("SCHOOL_ADMIN", school, null), original = person("CLASS_TEACHER", school, null), other = person("SUBJECT_TEACHER", school, null);
        period(teaches(original, maths, classA), classA, today, 1);
        UUID allocation = jdbc.queryForObject("SELECT subject_allocation_id FROM app.subject_allocation WHERE tenant_id=?", UUID.class, tenant);
        as(admin);
        assertThat(activity()).containsExactly(original.user());
        UUID cover = assign(admin, school, allocation, null, other, today, today);
        assertThat(activity()).containsExactly(other.user());
        substitutes.end(tenant, admin.principal(), cover);
        assertThat(activity()).containsExactly(original.user());
    }

    /** Whom the daily job counts for today's published periods; what it writes is undone. */
    private List<UUID> activity() {
        List<UUID> counted = new ArrayList<>();
        inSavepoint(() -> {
            org.springframework.test.util.ReflectionTestUtils.invokeMethod(new com.edu360.api.engagement.EngagementDailyJob(null, jdbc, null, mock(org.springframework.transaction.PlatformTransactionManager.class)),
                    "materializeTeacherMarking", tenant, school, today, "Asia/Kolkata", office);
            counted.addAll(jdbc.queryForList("SELECT subject_id FROM app.engagement_daily_activity WHERE tenant_id=? AND activity_kind='TEACHER_MARKING'", UUID.class, tenant));
        });
        return counted;
    }

    @Test
    void theMigrationPutsBackAMinimumThatALaterOneSwitchedOff() throws Exception {
        jdbc.update("UPDATE app.attendance_threshold_policy SET is_active=false WHERE tenant_id=? AND institution_id=?", tenant, school);
        jdbc.update("INSERT INTO app.attendance_threshold_policy(tenant_id,attendance_threshold_policy_id,institution_id,minimum_attendance_percentage,effective_from,is_active,created_by,updated_by) VALUES (?,?,?,80,?,true,?,?)",
                tenant, UUID.randomUUID(), school, today.plusDays(5), office, office);
        String sql = Files.readString(Path.of("..", "sql", "175_v41_attendance_features.sql")).replace("\r\n", "\n");
        String repair = sql.substring(sql.indexOf("UPDATE app.attendance_threshold_policy old"));
        for (int run = 0; run < 2; run++) {
            jdbc.execute(repair.substring(0, repair.indexOf(";")));
            assertThat(jdbc.queryForList("SELECT minimum_attendance_percentage::int||' '||COALESCE(effective_to::text,'-') FROM app.attendance_threshold_policy WHERE tenant_id=? AND institution_id=? AND is_active ORDER BY effective_from",
                    String.class, tenant, school)).containsExactly("75 " + today.plusDays(4), "80 -");
        }
    }

    // ---------------------------------------------------------------- online periods

    @Test
    void aPeriodGoesOnlineAndBackAndOnlyItsTeacherOrTodaysSubstituteGetsTheLink() {
        Actor hod = person("HEAD_OF_DEPARTMENT", college, science), artsHod = person("HEAD_OF_DEPARTMENT", college, arts), principal = person("PRINCIPAL_COLLEGE", college, null);
        Actor original = person("PROFESSOR", college, science), other = person("ASSISTANT_PROFESSOR", college, arts), learner = person("STUDENT_COLLEGE", college, null);
        UUID allocation = teaches(original, physics, scienceSection), slot = period(allocation, scienceSection, today, 1);
        jdbc.update("UPDATE app.student_profile SET user_account_id=? WHERE student_profile_id=?", learner.user(), student(scienceSection, college, 60));
        Instant later = Instant.now().plusSeconds(3600);
        asApplication();
        for (Actor wrong : List.of(artsHod, principal, original)) {
            as(wrong);
            denied(() -> online.set(tenant, wrong.principal(), slot, true));
            denied(() -> online.details(tenant, wrong.principal(), slot));
        }
        as(original);
        refused("MEETING_NOT_ONLINE", () -> online.join(tenant, original.principal(), slot));
        as(hod);
        assertThat(online.set(tenant, hod.principal(), slot, true)).containsEntry("online", true).containsEntry("connected", false).doesNotContainKeys("meeting", "problem");
        assertThat(online.details(tenant, hod.principal(), slot)).containsEntry("nextDate", today).containsEntry("links", List.of());
        refused("MEETING_APP_NOT_CONNECTED", () -> online.createMeeting(tenant, hod.principal(), slot, today));
        refused("MEETING_DATE_WRONG_DAY", () -> link(hod, slot, today.plusDays(1), later));
        link(hod, slot, today.plusDays(7), later);
        as(original);
        refused("MEETING_LINK_MISSING", () -> online.join(tenant, original.principal(), slot));
        as(hod);
        String firstCode = link(hod, slot, today, later), code = link(hod, slot, today, later);
        as(original);
        assertThat(online.join(tenant, original.principal(), slot)).containsEntry("meetingUrl", "https://meet.example.test/room");
        as(learner);
        refused("MEETING_CODE_NEEDED", () -> online.join(tenant, learner.principal(), slot));
        refused("ONLINE_SESSION_ACCESS_DENIED", () -> timetable.accessOnlineMeeting(tenant, learner.principal(), firstCode));
        assertThat(timetable.accessOnlineMeeting(tenant, learner.principal(), code)).containsEntry("meetingUrl", "https://meet.example.test/room");
        as(other);
        denied(() -> online.join(tenant, other.principal(), slot));
        as(hod);
        UUID cover = assign(hod, college, allocation, null, other, today, today);
        as(other);
        assertThat(online.join(tenant, other.principal(), slot)).containsKey("meetingUrl");
        for (Actor viewer : List.of(other, original, learner, hod, principal)) {
            as(viewer);
            assertThat(timetable.listFiltered(tenant, viewer.principal(), college, scienceSection, null, null, null, null, today, null)).singleElement()
                    .satisfies(row -> assertThat(row).containsEntry("can_join", viewer != principal));
        }
        as(hod);
        substitutes.end(tenant, hod.principal(), cover);
        as(other);
        denied(() -> online.join(tenant, other.principal(), slot));

        as(hod);
        online.set(tenant, hod.principal(), slot, false);
        assertThat(jdbc.queryForList("SELECT DISTINCT status FROM app.meeting_link WHERE tenant_id=?", String.class, tenant)).containsExactly("CANCELLED");
        as(learner);
        refused("ONLINE_SESSION_ACCESS_DENIED", () -> timetable.accessOnlineMeeting(tenant, learner.principal(), code));
        as(hod);
        online.set(tenant, hod.principal(), slot, true);
        as(original);
        refused("MEETING_LINK_MISSING", () -> online.join(tenant, original.principal(), slot));
        as(hod);
        link(hod, slot, today, later);
        as(original);
        assertThat(online.join(tenant, original.principal(), slot)).containsKey("meetingUrl");
    }

    @Test
    void aConnectedMeetingAppMakesTheLinkAndADraftStillNeedsOneToBePublished() {
        Actor admin = person("COLLEGE_ADMIN", college, null), original = person("PROFESSOR", college, science);
        UUID allocation = teaches(original, physics, scienceSection), slot = period(allocation, scienceSection, today, 1);
        jdbc.update("UPDATE app.timetable_slot SET status='DRAFT' WHERE timetable_slot_id=?", slot);
        asApplication();
        as(admin);
        online.setProvider(new PretendMeetingProvider());
        assertThat(online.set(tenant, admin.principal(), slot, true)).containsEntry("connected", true).extractingByKey("meeting").isNotNull();
        assertThat(online.set(tenant, admin.principal(), slot, true)).doesNotContainKey("meeting");
        refused("MEETING_DATE_WRONG_DAY", () -> online.createMeeting(tenant, admin.principal(), slot, today.plusDays(2)));
        refused("MEETING_DATE_PAST", () -> online.createMeeting(tenant, admin.principal(), slot, today.minusDays(7)));
        assertThat(online.createMeeting(tenant, admin.principal(), slot, today.plusDays(7))).containsKey("accessToken");
        inSavepoint(() -> assertThat(timetable.publishSlot(tenant, admin.principal(), college, slot)).containsEntry("status", "PUBLISHED"));

        // Moved to another weekday: the links of the old day are gone, so it needs a new one before it can be published.
        LocalDate moved = today.plusDays(1);
        timetable.updateSlot(tenant, admin.principal(), college, slot, moved.getDayOfWeek().getValue(), 1, "09:00:00", "10:00:00", null);
        refused("ONLINE_MEETING_LINK_REQUIRED", () -> timetable.publishSlot(tenant, admin.principal(), college, slot));
        online.setProvider(onlineClass -> { throw new IllegalStateException("down"); });
        refused("MEETING_APP_FAILED", () -> online.createMeeting(tenant, admin.principal(), slot, moved));
        online.set(tenant, admin.principal(), slot, false);
        assertThat(online.set(tenant, admin.principal(), slot, true)).containsEntry("online", true).extractingByKey("problem").asString().contains("did not answer");
        assertThat(jdbc.queryForObject("SELECT is_online FROM app.timetable_slot WHERE timetable_slot_id=?", Boolean.class, slot)).isTrue();
        online.set(tenant, admin.principal(), slot, false);
        assertThat(timetable.publishSlot(tenant, admin.principal(), college, slot)).containsEntry("is_online", false);
    }

    @Test
    void theNextOnlineClassSkipsAlternateWeeklyOffsAndHolidays() {
        Actor admin = person("COLLEGE_ADMIN", college, null), original = person("PROFESSOR", college, science);
        UUID slot = period(teaches(original, physics, scienceSection), scienceSection, today, 1);
        // Off every second week as counted inside the month: 1st, 3rd and 5th, or 2nd and 4th of this weekday.
        String half = ((today.getDayOfMonth() - 1) / 7 + 1) % 2 == 1 ? "ODD" : "EVEN";
        jdbc.update("INSERT INTO app.weekly_off_rule(tenant_id,weekly_off_rule_id,institution_id,day_of_week,occurrence,day_type,effective_from,created_by,updated_by) VALUES (?,?,?,?,?,'OFF',?,?,?)",
                tenant, UUID.randomUUID(), college, today.getDayOfWeek().getValue(), half, today.minusMonths(2), office, office);
        LocalDate next = today;
        while ((((next.getDayOfMonth() - 1) / 7 + 1) % 2 == 1) == half.equals("ODD")) next = next.plusDays(7);
        as(admin);
        assertThat(online.details(tenant, admin.principal(), slot)).containsEntry("nextDate", next);
        jdbc.update("INSERT INTO app.academic_calendar_event(tenant_id,academic_calendar_event_id,institution_id,academic_session_id,source_level,event_type,title,start_date,end_date,created_by,updated_by) VALUES (?,?,?,?,'INSTITUTION','LOCAL_HOLIDAY','Holiday',?,?,?,?)",
                tenant, UUID.randomUUID(), college, year, next, next, office, office);
        assertThat((LocalDate) online.details(tenant, admin.principal(), slot).get("nextDate")).isAfter(next);
    }

    /** A typed link; returns the code for the students. */
    private String link(Actor by, UUID slot, LocalDate day, Instant until) {
        return (String) timetable.createMeetingLink(tenant, by.principal(), college, slot, day, "ZOOM", "https://meet.example.test/room", null, until).get("accessToken");
    }

    // ---------------------------------------------------------------- short forms

    private BigDecimal current(Actor by, UUID department) {
        return (BigDecimal) attendance.threshold(tenant, by.principal(), college, department).get("minimum_attendance_percentage");
    }

    private List<Map<String, Object>> minimums(Actor by) { return rows(rules.rules(tenant, by.principal(), college), "minimums"); }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Map<String, Object> answer, String name) { return (List<Map<String, Object>>) answer.get(name); }

    private UUID assign(Actor by, UUID institution, UUID allocation, UUID section, Actor substitute, LocalDate start, LocalDate end) {
        return (UUID) substitutes.assign(tenant, by.principal(), new SubstituteService.AssignRequest(institution, allocation, section, substitute.staff(), start, end)).get("id");
    }

    private Map<String, Object> open(Actor by, UUID institution, UUID section, UUID slot, UUID allocation, LocalDate day, String kind, UUID student) {
        return attendance.createSession(tenant, by.principal(), institution, section, null, slot, allocation, day, kind, false, List.of(new AttendanceItem(enrollment(student), "PRESENT")));
    }

    private void openAsAssigned(Actor by, UUID slot, UUID allocation, LocalDate day) {
        attendance.createSession(tenant, by.principal(), college, scienceSection, null, slot, allocation, day, "PERIOD", false, List.of());
    }

    private Map<UUID, String> tickets(Actor admin, List<UUID> students) {
        UUID cycle = UUID.randomUUID();
        jdbc.update("INSERT INTO app.exam_cycle(tenant_id,exam_cycle_id,institution_id,academic_session_id,cycle_name,cycle_type,start_date,end_date,created_by,updated_by) VALUES (?,?,?,?,'Term','INTERNAL',?,?,?,?)",
                tenant, cycle, school, year, today, today.plusDays(5), office, office);
        asApplication();
        as(admin);
        exams.generateHallTickets(tenant, admin.principal(), cycle);
        Map<UUID, String> found = new TreeMap<>();
        jdbc.query("SELECT student_profile_id,ineligible_reason FROM app.hall_ticket WHERE tenant_id=? AND exam_cycle_id=?", rs -> {
            found.put(rs.getObject(1, UUID.class), rs.getString(2));
        }, tenant, cycle);
        assertThat(found.keySet()).containsExactlyInAnyOrderElementsOf(students);
        return found;
    }

    /** Puts back the percentage and the eligibility rule of before 175, from the rollback file; undone by the savepoint. */
    private void before175() throws Exception {
        String sql = Files.readString(Path.of("..", "sql", "175r_v41_attendance_features_rollback.sql")).replace("\r\n", "\n");
        String rule = sql.substring(sql.indexOf("CREATE OR REPLACE FUNCTION app.fn_attendance_exam_eligibility"));
        jdbc.execute(rule.substring(0, rule.indexOf("$$;") + 3));
        String view = sql.substring(sql.indexOf("CREATE OR REPLACE VIEW app.v_attendance_percentage"));
        jdbc.execute(view.substring(0, view.indexOf(";") + 1));
    }

    private void refused(String code, Runnable call) {
        assertThatThrownBy(() -> inSavepoint(call)).isInstanceOfSatisfying(BusinessRuleViolationException.class,
                refused -> assertThat(refused.getErrorCode()).as(refused.getMessage()).isEqualTo(code));
    }

    private void dbRefused(String code, Runnable call) { assertThatThrownBy(() -> inSavepoint(call)).hasMessageContaining(code); }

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

    private Actor person(String role, UUID institution, UUID department) {
        UUID user = UUID.randomUUID(), assignment = UUID.randomUUID(), staff = null, profile = null;
        String name = role + " " + ++number;
        ScopeType scope = institution == null ? ScopeType.TENANT : department == null ? ScopeType.INSTITUTION : ScopeType.DEPARTMENT;
        jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,'STAFF',?,?,'ACTIVE',?,?)",
                tenant, user, name, user + "@example.test", office, office);
        jdbc.update("INSERT INTO app.user_role_assignment(tenant_id,user_role_assignment_id,user_account_id,role_definition_id,scope_type,institution_id,department_id,effective_from,created_by,updated_by) VALUES (?,?,?,?,?,?,?,now()-interval '1 day',?,?)",
                tenant, assignment, user, role(role), scope.name(), institution, department, office, office);
        if (institution != null) {
            profile = UUID.randomUUID();
            staff = UUID.randomUUID();
            jdbc.update("INSERT INTO app.staff_profile(tenant_id,staff_profile_id,user_account_id,staff_code,full_name,created_by,updated_by) VALUES (?,?,?,?,?,?,?)",
                    tenant, profile, user, "T-" + number, name, office, office);
            jdbc.update("INSERT INTO app.staff_assignment(tenant_id,staff_assignment_id,staff_profile_id,institution_id,department_id,designation,effective_from,created_by,updated_by) VALUES (?,?,?,?,?,'Teacher',?,?,?)",
                    tenant, staff, profile, institution, department, today.minusMonths(6), office, office);
        }
        return new Actor(user, new TenantPrincipal(tenant, user, UserType.STAFF, name, false), role, assignment, scope, institution, department, staff, profile);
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

    // ---------------------------------------------------------------- data

    private void seed() {
        gucs("ALL", "");
        jdbc.update("INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES (?,'UNIVERSITY_GROUP')", tenant);
        jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,'STAFF','Office',?,'ACTIVE',?,?)",
                tenant, office, office + "@example.test", office, office);
        year = UUID.randomUUID();
        jdbc.update("INSERT INTO app.academic_session(tenant_id,academic_session_id,session_label,start_date,end_date,academic_year,status,created_by,updated_by) VALUES (?,?,'This year',?,?,?,'ACTIVE',?,?)",
                tenant, year, today.minusMonths(3), today.plusMonths(8), today.getYear(), office, office);
        institution(college, "COLLEGE", "NORTH");
        institution(school, "SCHOOL", "OAK");
        scienceSection = department(science, "SCI");
        artsSection = department(arts, "ART");
        physics = offering(college, "PHY", semesterOf(scienceSection), null);
        history = offering(college, "HIS", semesterOf(artsSection), null);
        UUID grade = UUID.randomUUID();
        jdbc.update("INSERT INTO app.school_class(tenant_id,class_id,institution_id,display_order,class_name,created_by,updated_by) VALUES (?,?,?,5,'Class 5',?,?)", tenant, grade, school, office, office);
        classA = section(school, "A", null, grade);
        classB = section(school, "B", null, grade);
        maths = offering(school, "MAT", null, grade);
    }

    private void institution(UUID id, String type, String code) {
        jdbc.update("INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,status,created_by,updated_by) VALUES (?,?,?,?,?,'DRAFT',?,?)",
                tenant, id, type, code, "Institution " + code, office, office);
    }

    private UUID department(UUID id, String code) {
        UUID program = UUID.randomUUID(), programYear = UUID.randomUUID(), semester = UUID.randomUUID();
        jdbc.update("INSERT INTO app.department(tenant_id,department_id,institution_id,department_code,department_name,created_by,updated_by) VALUES (?,?,?,?,?,?,?)", tenant, id, college, code, "Dept " + code, office, office);
        jdbc.update("INSERT INTO app.program(tenant_id,program_id,institution_id,department_id,program_code,program_name,duration_years,created_by,updated_by) VALUES (?,?,?,?,?,?,3,?,?)", tenant, program, college, id, "B" + code, "B " + code, office, office);
        jdbc.update("INSERT INTO app.program_year(tenant_id,program_year_id,institution_id,program_id,year_number,label,created_by,updated_by) VALUES (?,?,?,?,1,'Year 1',?,?)", tenant, programYear, college, program, office, office);
        jdbc.update("INSERT INTO app.semester(tenant_id,semester_id,institution_id,program_year_id,semester_number,label,created_by,updated_by) VALUES (?,?,?,?,1,'Semester 1',?,?)", tenant, semester, college, programYear, office, office);
        return section(college, "A", semester, null);
    }

    private UUID section(UUID institution, String name, UUID semester, UUID grade) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.section(tenant_id,section_id,institution_id,academic_session_id,semester_id,class_id,section_name,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?)", tenant, id, institution, year, semester, grade, name, office, office);
        return id;
    }

    private UUID semesterOf(UUID section) { return jdbc.queryForObject("SELECT semester_id FROM app.section WHERE section_id=?", UUID.class, section); }

    private UUID offering(UUID institution, String code, UUID semester, UUID grade) {
        UUID subject = UUID.randomUUID(), offering = UUID.randomUUID();
        jdbc.update("INSERT INTO app.subject(tenant_id,subject_id,institution_id,subject_code,subject_name,created_by,updated_by) VALUES (?,?,?,?,?,?,?)", tenant, subject, institution, code, "Subject " + code, office, office);
        jdbc.update("INSERT INTO app.course_offering(tenant_id,course_offering_id,institution_id,academic_session_id,semester_id,class_id,subject_id,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?)", tenant, offering, institution, year, semester, grade, subject, office, office);
        return offering;
    }

    private void classTeacher(UUID section, Actor who) { jdbc.update("UPDATE app.section SET class_teacher_user_id=? WHERE section_id=?", who.user(), section); }

    private UUID teaches(Actor who, UUID offering, UUID section) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.subject_allocation(tenant_id,subject_allocation_id,institution_id,course_offering_id,section_id,staff_assignment_id,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)",
                tenant, id, who.institution(), offering, section, who.staff(), office, office);
        return id;
    }

    /** A published period of one hour on the weekday of the given day. */
    private UUID period(UUID allocation, UUID section, LocalDate day, int periodNo) {
        UUID id = UUID.randomUUID(), institution = jdbc.queryForObject("SELECT institution_id FROM app.section WHERE section_id=?", UUID.class, section);
        jdbc.update("INSERT INTO app.timetable_slot(tenant_id,timetable_slot_id,institution_id,academic_session_id,section_id,subject_allocation_id,period_no,day_of_week,start_time,end_time,valid_from,status,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,make_time(?,0,0),make_time(?,0,0),?,'DRAFT',?,?)",
                tenant, id, institution, year, section, allocation, periodNo, day.getDayOfWeek().getValue(), 8 + periodNo, 9 + periodNo, today.minusMonths(2), office, office);
        jdbc.update("UPDATE app.timetable_slot SET status='PUBLISHED' WHERE timetable_slot_id=?", id);
        return id;
    }

    private UUID student(UUID section, UUID institution, int joinedDaysAgo) {
        UUID profile = UUID.randomUUID();
        jdbc.update("INSERT INTO app.student_profile(tenant_id,student_profile_id,institution_id,student_code,full_name,created_by,updated_by) VALUES (?,?,?,?,'Student',?,?)", tenant, profile, institution, "S-" + ++number, office, office);
        jdbc.update("INSERT INTO app.student_enrollment(tenant_id,enrollment_id,student_profile_id,institution_id,academic_session_id,section_id,started_on,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?)",
                tenant, UUID.randomUUID(), profile, institution, year, section, today.minusDays(joinedDaysAgo), office, office);
        return profile;
    }

    private UUID enrollment(UUID student) { return jdbc.queryForObject("SELECT enrollment_id FROM app.student_enrollment WHERE student_profile_id=?", UUID.class, student); }

    private void register(UUID section, Actor teacher, int daysAgo, boolean sent, Map<UUID, String> marks) {
        classTeacher(section, teacher);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.attendance_session(tenant_id,attendance_session_id,institution_id,section_id,session_kind,attendance_date,academic_year,held_status,marked_by_user_id,marked_as,created_by,updated_by) VALUES (?,?,?,?,'DAILY',?,?,'HELD',?,'ASSIGNED',?,?)",
                tenant, id, school, section, today.minusDays(daysAgo), today.getYear(), teacher.user(), office, office);
        marks.forEach((student, status) -> jdbc.update("INSERT INTO app.attendance_entry(tenant_id,attendance_entry_id,institution_id,attendance_session_id,enrollment_id,academic_year,status,recorded_via,recorded_by_user_id,created_by,updated_by) VALUES (?,?,?,?,?,?,?,'MANUAL',?,?,?)",
                tenant, UUID.randomUUID(), school, id, enrollment(student), today.getYear(), status, teacher.user(), office, office));
        if (sent) jdbc.update("UPDATE app.attendance_session SET submitted_at=now() WHERE attendance_session_id=?", id);
    }

    private UUID approvedLeave(Actor who, LocalDate from, LocalDate to) {
        UUID id = UUID.randomUUID(), type = UUID.randomUUID();
        jdbc.execute("SET LOCAL session_replication_role=replica");
        jdbc.update("INSERT INTO app.leave_request(tenant_id,leave_request_id,institution_id,requested_by_user_id,for_staff_profile_id,leave_type_id,unit,start_date,end_date,reason,days_counted,process_code,approval_request_id,status,submitted_at,created_by,updated_by) VALUES (?,?,?,?,?,?,'FULL_DAY',?,?,'Family',3,'LEAVE_TEST',?,'APPROVED',now(),?,?)",
                tenant, id, who.institution(), who.user(), who.profile(), type, from, to, UUID.randomUUID(), office, office);
        jdbc.execute("SET LOCAL session_replication_role=origin");
        return id;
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
                        && Objects.equals(a.getInstitutionId(), c.getArgument(3)) && Objects.equals(a.getDepartmentId(), c.getArgument(4))).toList());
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
        return new ArrayList<>(jdbc.query("SELECT user_role_assignment_id,role_definition_id,scope_type,institution_id,department_id FROM app.user_role_assignment WHERE tenant_id=? AND user_account_id=? AND status='ACTIVE'",
                (rs, n) -> UserRoleAssignment.builder().id(new UserRoleAssignmentId(tenant, rs.getObject(1, UUID.class))).userAccountId(user)
                        .roleDefinitionId(rs.getObject(2, UUID.class)).scopeType(ScopeType.valueOf(rs.getString(3))).institutionId(rs.getObject(4, UUID.class))
                        .departmentId(rs.getObject(5, UUID.class)).effectiveFrom(Instant.now().minusSeconds(60)).status(AssignmentStatus.ACTIVE).build(), tenant, user));
    }
}
