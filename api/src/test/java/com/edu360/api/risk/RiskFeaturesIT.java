package com.edu360.api.risk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.PlatformTransactionManager;

import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.guardian.GuardianChildReadGuard;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.UserType;
import com.edu360.api.learning.LearningAccess;
import com.edu360.api.platformops.TenantSystemActorProvisioner;
import com.edu360.api.platformops.entitlement.ModuleEntitlementService;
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
import com.edu360.api.selfservice.UserNotification;
import com.edu360.api.selfservice.UserNotificationRepository;
import com.edu360.api.student.TeacherSectionAccess;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;

/**
 * Risk flags, alerts, limits, list, remarks and the family view on a real Postgres, for one school and one college.
 *
 * The test data is written by the login user, then every service call runs as the application role edu_app with row
 * security on. Permissions are not mocked: the real evaluator reads the grants that the reference data gives each role.
 * All of it is one transaction that is rolled back.
 * Run: set EDU360_T10_JDBC_URL, _USER and _PASSWORD (a superuser of a database with all migrations), then
 * mvnw -Dtest=RiskFeaturesIT test
 */
@EnabledIfEnvironmentVariable(named = "EDU360_T10_JDBC_URL", matches = ".+")
class RiskFeaturesIT {
    private final UUID tenant = UUID.randomUUID(), office = UUID.randomUUID();
    private final UUID school = UUID.randomUUID(), college = UUID.randomUUID();
    private final LocalDate today = LocalDate.now(RiskCalculator.DEFAULT_ZONE);
    private Connection connection;
    private JdbcTemplate jdbc;
    private RiskCalculator calculator;
    private RiskAlerts alerts;
    private RiskJob job;
    private RiskService service;
    private int number;

    private UUID schoolYear, lastYear, collegeYear, class8, sectionA, sectionB, oldSection;
    private UUID maths, science, mathsNow, mathsLastYear, scienceNow;
    private UUID physicsDept, artsDept, semPhysics, semArts, physicsSection, artsSection;
    private UUID optics, poetry, opticsOffering, poetryOffering;

    private record Actor(UUID user, TenantPrincipal principal, String role, UUID assignment, ScopeType scope, UUID staffAssignment) {}
    private record Student(UUID profile, UUID enrollment, Actor login, Actor parent, UUID institution, UUID section) {}

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection(System.getenv("EDU360_T10_JDBC_URL"),
                System.getenv("EDU360_T10_JDBC_USER"), System.getenv("EDU360_T10_JDBC_PASSWORD"));
        connection.setAutoCommit(false);
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        PermissionEvaluatorService permissions = evaluator();
        RiskThresholds thresholds = new RiskThresholds(jdbc);
        calculator = new RiskCalculator(jdbc, thresholds);
        alerts = new RiskAlerts(jdbc, new InAppNotifier(notificationRows(), mock(PlatformTransactionManager.class)));
        job = new RiskJob(mock(TenantRepository.class), mock(TenantSystemActorProvisioner.class), mock(ModuleEntitlementService.class), jdbc, calculator, alerts);
        GuardianChildReadGuard guard = mock(GuardianChildReadGuard.class);
        when(guard.requireActiveGuardianChild(any(), any(), any())).thenAnswer(c -> linkedChild(((TenantPrincipal) c.getArgument(1)).userAccountId(), c.getArgument(2)));
        service = new RiskService(jdbc, new LearningAccess(jdbc, permissions), new TeacherSectionAccess(jdbc), permissions, guard, thresholds, mock(AuditLogService.class));
        seed();
    }

    @AfterEach
    void undoEverything() throws Exception {
        TenantContext.clear();
        connection.rollback();
        connection.close();
    }

    // ---------------------------------------------------------------- attendance level and alerts

    @Test
    void theFirstLevelOfAStudentIsNeverAnAlert() {
        Student s = student(school, schoolYear, sectionA);
        calculate(school);
        assertThat(flag(s)).as("nothing held yet").containsEntry("attendance_percent", null).containsEntry("attendance_level", "NORMAL").containsEntry("academic_risk", false);
        mark(s, 10, 13, "PRESENT");
        mark(s, 1, 2, "ABSENT");
        mark(s, 0, 0, "PRESENT");
        calculate(school);
        assertThat(flag(s)).containsEntry("attendance_level", "WARNING").containsEntry("academic_risk", true).containsEntry("level_changed_at", null);
        assertThat(percent(s)).isEqualTo("71.43");
        assertThat(send()).isZero();
        assertThat(notifications()).isEmpty();
    }

    @Test
    void parentClassTeacherAndMentorHearAboutASchoolChangeOnceAndTheStudentDoesNot() {
        Actor classTeacher = teacher("CLASS_TEACHER", school), mentor = teacher("SUBJECT_TEACHER", school), other = teacher("SUBJECT_TEACHER", school);
        jdbc.update("UPDATE app.section SET class_teacher_user_id=? WHERE section_id=?", classTeacher.user(), sectionA);
        mentors(mentor, sectionA, school);
        jdbc.update("INSERT INTO app.class_teacher_assignment(tenant_id,class_teacher_assignment_id,institution_id,section_id,staff_assignment_id,effective_from,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)",
                tenant, UUID.randomUUID(), school, sectionA, classTeacher.staffAssignment(), today.minusMonths(1), office, office);
        teaches(other, mathsNow, sectionA, null);
        Student s = student(school, schoolYear, sectionA);
        mark(s, 10, 13, "PRESENT");
        calculate(school);
        mark(s, 5, 6, "ABSENT");
        assertThat(calculate(school)).isEqualTo(1);
        assertThat(flag(s)).containsEntry("attendance_level", "WARNING").containsEntry("previous_attendance_level", "NORMAL");
        assertThat(send()).isEqualTo(1);
        assertThat(told()).containsExactlyInAnyOrder(s.parent().user(), classTeacher.user(), mentor.user());
        assertThat(send()).as("same change again").isZero();
        assertThat(calculate(school)).as("nothing new to write").isZero();
        jdbc.update("UPDATE app.risk_flag SET level_alerted_at=NULL WHERE enrollment_id=?", s.enrollment());
        send();
        assertThat(told()).as("the dedupe key stops a second message for one change").hasSize(3);

        mark(s, 4, 4, "ABSENT");
        calculate(school);
        assertThat(flag(s)).containsEntry("attendance_level", "CRITICAL");
        send();
        assertThat(told()).hasSize(6);
        mark(s, 14, 40, "PRESENT");
        calculate(school);
        assertThat(flag(s)).containsEntry("attendance_level", "NORMAL");
        send();
        assertThat(told()).as("getting better is told too").hasSize(9);
        assertThat(notifications()).allSatisfy(n -> assertThat(n.get("trigger_code")).isEqualTo("RISK_LEVEL_CHANGED"));
    }

    @Test
    void aCollegeChangeReachesStudentParentAndTheRightHodAndRespectsTheContactChoice() {
        Actor hod = staff("HEAD_OF_DEPARTMENT", college, physicsDept);
        staff("HEAD_OF_DEPARTMENT", college, artsDept);
        Student s = student(college, collegeYear, physicsSection), silent = student(college, collegeYear, physicsSection);
        jdbc.update("UPDATE app.student_guardian_link SET contact_authorized=false WHERE student_profile_id=?", silent.profile());
        for (Student x : List.of(s, silent)) mark(x, 10, 13, "PRESENT");
        calculate(college);
        for (Student x : List.of(s, silent)) mark(x, 5, 8, "ABSENT");
        calculate(college);
        assertThat(send()).isEqualTo(2);
        assertThat(told()).containsExactlyInAnyOrder(s.login().user(), s.parent().user(), hod.user(), silent.login().user(), hod.user());
        assertThat(notifications()).filteredOn(n -> s.parent().user().equals(n.get("recipient_user_id"))).singleElement()
                .satisfies(n -> assertThat((String) n.get("body")).isEqualTo("Attendance is now 50%. Level: Needs support. Open Progress and support to see the reasons."));
    }

    @Test
    void onlySubmittedHeldRegistersCountAndACorrectionReplacesTheMark() {
        Student s = student(school, schoolYear, sectionA);
        mark(s, 1, 4, "PRESENT");
        UUID wrong = register(s, today.minusDays(5), "ABSENT", "HELD", true);
        register(s, today.minusDays(6), "ABSENT", "NOT_HELD", true);
        register(s, today.minusDays(7), "NOT_HELD", "HELD", true);
        calculate(school);
        assertThat(percent(s)).isEqualTo("80.00");
        register(s, today, "ABSENT", "HELD", false);
        calculate(school);
        assertThat(percent(s)).as("a draft register is not final").isEqualTo("80.00");
        correct(wrong, "ABSENT", "PRESENT");
        calculate(school);
        assertThat(percent(s)).isEqualTo("100.00");
    }

    @Test
    void thePercentageIsTheSameAsTheAttendanceView() {
        Student a = student(school, schoolYear, sectionA), b = student(school, schoolYear, sectionA), c = student(college, collegeYear, physicsSection);
        for (int day = 1; day <= 7; day++) {
            UUID session = session(sectionA, school, today.minusDays(day), "HELD", true);
            entry(session, a, day % 3 == 0 ? "ABSENT" : "PRESENT");
            entry(session, b, day % 2 == 0 ? "ON_APPROVED_LEAVE" : "PRESENT");
        }
        correct(register(c, today.minusDays(3), "ABSENT", "HELD", true), "ABSENT", "PRESENT");
        register(c, today.minusDays(2), "ABSENT", "HELD", true);
        calculate(school);
        calculate(college);
        for (Student s : List.of(a, b, c)) {
            assertThat(percent(s)).isEqualTo(jdbc.queryForObject("SELECT standard_percentage::text FROM app.v_attendance_percentage WHERE enrollment_id=?", String.class, s.enrollment()));
        }
        assertThat(percent(b)).as("approved leave counts as absent").isEqualTo("57.14");
    }

    // ---------------------------------------------------------------- absent in a row

    @Test
    void holidaysAndWeeklyOffsNeitherBreakNorAddToTheDaysInARow() {
        Student s = student(school, schoolYear, sectionA);
        mark(s, 10, 40, "PRESENT");
        mark(s, 5, 6, "ABSENT");
        calculate(school);
        assertThat(flag(s)).containsEntry("continuous_absence", false).containsEntry("absent_days_in_row", 2);
        jdbc.update("INSERT INTO app.academic_calendar_event(tenant_id,academic_calendar_event_id,academic_session_id,institution_id,source_level,event_type,title,start_date,end_date,created_by,updated_by) VALUES (?,?,?,?,'INSTITUTION','LOCAL_HOLIDAY','Holiday',?,?,?,?)",
                tenant, UUID.randomUUID(), schoolYear, school, today.minusDays(4), today.minusDays(4), office, office);
        mark(s, 4, 4, "ABSENT");
        weeklyOff(school, today.minusDays(3));
        mark(s, 3, 3, "PRESENT");
        calculate(school);
        assertThat(flag(s)).as("a holiday adds nothing and a weekly off breaks nothing").containsEntry("absent_days_in_row", 2).containsEntry("academic_risk", false);
        mark(s, 2, 2, "ON_APPROVED_LEAVE");
        calculate(school);
        assertThat(flag(s)).as("approved leave counts").containsEntry("absent_days_in_row", 3).containsEntry("continuous_absence", true)
                .containsEntry("academic_risk", true).containsEntry("attendance_level", "NORMAL");
        // Present for one period of the day is a day present: the row starts again and the flag clears.
        mark(s, 1, 1, "ABSENT");
        mark(s, 1, 1, "PRESENT");
        calculate(school);
        assertThat(flag(s)).containsEntry("absent_days_in_row", 0).containsEntry("continuous_absence", false).containsEntry("academic_risk", false);
    }

    /** ODD means the 1st, 3rd and 5th of that weekday in the month, as the calendar and the timetable show it, not the week number of the year. */
    @Test
    void alternateWeeklyOffsFollowTheWeekOfTheMonth() {
        LocalDate day = today.minusDays(1);
        while (nth(day) % 2 == day.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR) % 2) day = day.minusDays(1);
        int ago = (int) java.time.temporal.ChronoUnit.DAYS.between(day, today);
        Student s = student(school, schoolYear, sectionA);
        mark(s, ago, ago + 2, "ABSENT");
        weeklyOff(school, day);
        String real = nth(day) % 2 == 1 ? "ODD" : "EVEN";
        jdbc.update("UPDATE app.weekly_off_rule SET occurrence=? WHERE institution_id=?", real, school);
        calculate(school);
        assertThat(flag(s)).as("off day").containsEntry("absent_days_in_row", 2);
        jdbc.update("UPDATE app.weekly_off_rule SET occurrence=? WHERE institution_id=?", real.equals("ODD") ? "EVEN" : "ODD", school);
        calculate(school);
        assertThat(flag(s)).as("working day").containsEntry("absent_days_in_row", 3);
    }

    private static int nth(LocalDate day) { return (day.getDayOfMonth() - 1) / 7 + 1; }

    // ---------------------------------------------------------------- marks

    @Test
    void lowMarksCountOnlyAfterPublishingAndClearAgain() {
        Student s = student(school, schoolYear, sectionA), other = student(school, schoolYear, sectionB);
        UUID cycle = cycle(school, schoolYear, null, today.minusDays(40));
        UUID paper = paper(cycle, mathsNow, today.minusDays(35));
        examMark(paper, s, 20, false);
        examMark(paper, other, 34, false);
        calculate(school);
        assertThat(flag(s)).as("not published yet").containsEntry("low_marks", false).containsEntry("academic_risk", false);
        UUID publication = publish(cycle, school, sectionA);
        calculate(school);
        assertThat(flag(s)).containsEntry("low_marks", true).containsEntry("low_mark_subjects", "Maths").containsEntry("academic_risk", true);
        assertThat(flag(other)).as("published for section A only").containsEntry("low_marks", false);
        direct(() -> jdbc.update("DELETE FROM app.result_publication WHERE result_publication_id=?", publication));
        calculate(school);
        assertThat(flag(s)).as("taken back").containsEntry("low_marks", false).containsEntry("low_mark_subjects", null);
        publish(cycle, school, null);
        UUID later = cycle(school, schoolYear, null, today.minusDays(20));
        examMark(paper(later, mathsNow, today.minusDays(15)), s, 60, false);
        UUID absentPaper = paper(later, scienceNow, today.minusDays(14));
        examMark(absentPaper, s, null, true);
        calculate(school);
        assertThat(flag(s)).as("the newer paper is not published").containsEntry("low_mark_subjects", "Maths");
        assertThat(flag(other)).as("34 is below 35").containsEntry("low_mark_subjects", "Maths");
        publish(later, school, null);
        calculate(school);
        assertThat(flag(s)).as("maths passed, absent in science").containsEntry("low_mark_subjects", "Science");
        direct(() -> jdbc.update("UPDATE app.exam_mark SET status='MODERATION_PENDING' WHERE exam_schedule_id=?", absentPaper));
        calculate(school);
        assertThat(flag(s)).as("a mark that is not approved is not used").containsEntry("low_marks", false);
    }

    @Test
    void aPublishedReportCardAlsoOpensTheMarks() {
        Student s = student(college, collegeYear, physicsSection);
        UUID cycle = cycle(college, collegeYear, semPhysics, today.minusDays(40));
        examMark(paper(cycle, opticsOffering, today.minusDays(35)), s, 10, false);
        calculate(college);
        assertThat(flag(s)).containsEntry("low_marks", false);
        direct(() -> jdbc.update("INSERT INTO app.report_card(tenant_id,report_card_id,institution_id,student_profile_id,academic_session_id,semester_id,verification_hash,status,published_at,created_by,updated_by) VALUES (?,?,?,?,?,?,?,'PUBLISHED',now(),?,?)",
                tenant, UUID.randomUUID(), college, s.profile(), collegeYear, semPhysics, "a".repeat(64), office, office));
        calculate(college);
        assertThat(flag(s)).containsEntry("low_mark_subjects", "Optics");
    }

    // ---------------------------------------------------------------- assignments

    @Test
    void missedWorkOfTheLast30DaysCounts() {
        Actor teacher = teacher("SUBJECT_TEACHER", school), professor = teacher("PROFESSOR", college);
        Student pupil = student(school, schoolYear, sectionA), learner = student(college, collegeYear, physicsSection);
        UUID one = assignment(teacher, school, mathsNow, sectionA, "PUBLISHED", -2), two = assignment(teacher, school, mathsNow, sectionA, "CLOSED", -20),
                old = assignment(teacher, school, mathsNow, sectionA, "CLOSED", -31);
        homework(one, pupil, "NOT_SUBMITTED");
        homework(old, pupil, "NOT_SUBMITTED");
        homework(two, pupil, "PENDING");
        UUID first = assignment(professor, college, opticsOffering, physicsSection, "PUBLISHED", -2);
        assignment(professor, college, opticsOffering, physicsSection, "PUBLISHED", -3);
        assignment(professor, college, opticsOffering, physicsSection, "PUBLISHED", 3);
        assignment(professor, college, opticsOffering, physicsSection, "DRAFT", -3);
        calculate(school);
        calculate(college);
        assertThat(flag(pupil)).containsEntry("missed_assignments_30d", 1).containsEntry("academic_risk", false);
        assertThat(flag(learner)).containsEntry("missed_assignments_30d", 2).containsEntry("academic_risk", true);
        jdbc.update("UPDATE app.homework_status SET status='NOT_SUBMITTED' WHERE assignment_id=?", two);
        submission(first, learner, "SUBMITTED");
        calculate(school);
        calculate(college);
        assertThat(flag(pupil)).containsEntry("missed_assignments_30d", 2).containsEntry("academic_risk", true);
        assertThat(flag(learner)).as("handed in late clears it").containsEntry("missed_assignments_30d", 1).containsEntry("academic_risk", false);
    }

    // ---------------------------------------------------------------- the sweep

    @Test
    void theSweepFindsWhatChangedAndLeavesTheRestAlone() {
        Actor teacher = teacher("PROFESSOR", college);
        Student a = student(school, schoolYear, sectionA), b = student(college, collegeYear, physicsSection), gone = student(school, schoolYear, sectionB);
        direct(() -> jdbc.update("UPDATE app.student_enrollment SET outcome='WITHDRAWN', ended_on=? WHERE enrollment_id=?", today, gone.enrollment()));
        asApplication();
        assertThat(sweep()).as("every current student gets a flag").isEqualTo(2);
        assertThat(sweep()).as("nothing changed").isZero();
        asOwner();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM app.risk_flag WHERE enrollment_id=?", Integer.class, gone.enrollment())).isZero();
        backdate();
        mark(a, 1, 1, "ABSENT");
        assertThat(sweep()).isEqualTo(1);
        assertThat(flag(a)).containsEntry("attendance_level", "CRITICAL");
        backdate();
        assignment(teacher, college, opticsOffering, physicsSection, "PUBLISHED", -1);
        assignment(teacher, college, opticsOffering, physicsSection, "PUBLISHED", -1);
        assertThat(sweep()).isEqualTo(1);
        assertThat(flag(b)).containsEntry("missed_assignments_30d", 2);
        backdate();
        UUID cycle = cycle(college, collegeYear, semPhysics, today.minusDays(40));
        examMark(paper(cycle, opticsOffering, today.minusDays(35)), b, 10, false);
        assertThat(sweep()).as("marks not published").isZero();
        direct(() -> jdbc.update("UPDATE app.exam_mark SET updated_at=now()-interval '9 days', created_at=now()-interval '9 days' WHERE tenant_id=?", tenant));
        publish(cycle, college, null);
        assertThat(sweep()).as("publishing alone is enough").isEqualTo(1);
        assertThat(flag(b)).containsEntry("low_mark_subjects", "Optics");
    }

    @Test
    void newLimitsAreUsedByTheNextSweep() {
        Actor admin = staff("SCHOOL_ADMIN", school, null);
        Student s = student(school, schoolYear, sectionA);
        mark(s, 1, 8, "PRESENT");
        mark(s, 9, 10, "ABSENT");
        assertThat(sweep()).isEqualTo(1);
        assertThat(flag(s)).containsEntry("attendance_level", "NORMAL");
        backdate();
        asApplication();
        as(admin);
        service.saveLimits(tenant, admin.principal(), school, new RiskThresholds.Limits(90, 80, 3, 2));
        assertThat(sweep()).isEqualTo(1);
        assertThat(flag(s)).as("80 is not below 80").containsEntry("attendance_level", "WARNING");
    }

    // ---------------------------------------------------------------- limits

    @Test
    void onlyTheOwnAdminSetsTheLimitsAndWrongOnesAreRefused() {
        Actor admin = staff("SCHOOL_ADMIN", school, null), collegeAdmin = staff("COLLEGE_ADMIN", college, null), principal = staff("SCHOOL_PRINCIPAL", school, null);
        asApplication();
        as(admin);
        assertThat(service.limits(tenant, admin.principal(), school)).containsEntry("warningPercent", 75).containsEntry("criticalPercent", 65)
                .containsEntry("absentDays", 3).containsEntry("missedAssignments", 2);
        assertThat(service.saveLimits(tenant, admin.principal(), school, new RiskThresholds.Limits(80, 60, 4, 3))).containsEntry("warningPercent", 80).containsEntry("absentDays", 4);
        service.saveLimits(tenant, admin.principal(), school, new RiskThresholds.Limits(80, 60, 5, 3));
        assertThat(jdbc.queryForList("SELECT version_no||status FROM app.setting_value WHERE tenant_id=? AND setting_key=? ORDER BY version_no", String.class, tenant, RiskThresholds.ABSENT_DAYS))
                .containsExactly("1SUPERSEDED", "2ACTIVE");
        for (RiskThresholds.Limits wrong : List.of(new RiskThresholds.Limits(60, 60, 3, 2), new RiskThresholds.Limits(101, 60, 3, 2), new RiskThresholds.Limits(75, 65, 0, 2),
                new RiskThresholds.Limits(75, 65, 3, 31), new RiskThresholds.Limits(null, 65, 3, 2))) {
            refused("VALIDATION_FAILED", () -> service.saveLimits(tenant, admin.principal(), school, wrong));
        }
        denied(() -> service.limits(tenant, admin.principal(), college));
        as(collegeAdmin);
        assertThat(service.limits(tenant, collegeAdmin.principal(), college)).as("each institution has its own").containsEntry("warningPercent", 75);
        denied(() -> service.saveLimits(tenant, collegeAdmin.principal(), school, new RiskThresholds.Limits(75, 65, 3, 2)));
        as(principal);
        denied(() -> service.saveLimits(tenant, principal.principal(), school, new RiskThresholds.Limits(75, 65, 3, 2)));
    }

    // ---------------------------------------------------------------- list

    @Test
    void eachRoleSeesItsOwnStudents() {
        Actor subject = teacher("SUBJECT_TEACHER", school), classTeacher = teacher("CLASS_TEACHER", school), groupTeacher = teacher("SUBJECT_TEACHER", school),
                mentor = teacher("SUBJECT_TEACHER", school), idle = teacher("SUBJECT_TEACHER", school), principal = staff("SCHOOL_PRINCIPAL", school, null),
                admin = staff("SCHOOL_ADMIN", school, null), management = staff("MANAGEMENT", school, null), accountant = staff("SCHOOL_ACCOUNTANT", school, null);
        Student a = student(school, schoolYear, sectionA), b = student(school, schoolYear, sectionB);
        teaches(subject, mathsNow, sectionA, null);
        jdbc.update("UPDATE app.section SET class_teacher_user_id=? WHERE section_id=?", classTeacher.user(), sectionB);
        UUID group = group(mathsNow, "Olympiad", school);
        member(group, b, school);
        teaches(groupTeacher, mathsNow, null, group);
        mentors(mentor, sectionA, school);
        for (Student s : List.of(a, b)) mark(s, 1, 2, "ABSENT");
        calculate(school);
        asApplication();
        assertThat(seen(subject, school)).containsExactly(a.enrollment());
        assertThat(seen(classTeacher, school)).containsExactly(b.enrollment());
        assertThat(seen(groupTeacher, school)).containsExactly(b.enrollment());
        assertThat(seen(mentor, school)).containsExactly(a.enrollment());
        assertThat(seen(idle, school)).isEmpty();
        for (Actor whole : List.of(principal, admin, management)) assertThat(seen(whole, school)).as(whole.role()).containsExactlyInAnyOrder(a.enrollment(), b.enrollment());
        for (Actor none : List.of(accountant, a.login(), a.parent())) denied(() -> seen(none, school));
        denied(() -> seen(principal, college));
        as(subject);
        assertThat(service.classes(tenant, subject.principal(), school)).singleElement().satisfies(c -> assertThat(c).containsEntry("className", "Class 8 - A"));
        assertThatThrownBy(() -> service.student(tenant, subject.principal(), school, b.enrollment())).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void anHodSeesTheOwnDepartmentAndTheFiltersWork() {
        Actor hod = staff("HEAD_OF_DEPARTMENT", college, physicsDept), otherHod = staff("HEAD_OF_DEPARTMENT", college, artsDept), head = staff("PRINCIPAL_COLLEGE", college, null);
        Student critical = student(college, collegeYear, physicsSection), warning = student(college, collegeYear, physicsSection), fine = student(college, collegeYear, physicsSection),
                arts = student(college, collegeYear, artsSection);
        mark(critical, 1, 4, "ABSENT");
        mark(warning, 1, 7, "PRESENT");
        mark(warning, 8, 10, "ABSENT");
        mark(fine, 1, 4, "PRESENT");
        mark(arts, 1, 2, "ABSENT");
        calculate(college);
        asApplication();
        assertThat(seen(hod, college)).containsExactly(critical.enrollment(), warning.enrollment());
        assertThat(seen(otherHod, college)).containsExactly(arts.enrollment());
        assertThat(seen(head, college)).hasSize(3);
        Map<String, Object> all = service.list(tenant, head.principal(), college, "ALL", physicsSection, null, 0, 2);
        assertThat(all).containsEntry("total", 3L);
        assertThat(students(all)).hasSize(2);
        assertThat(students(service.list(tenant, head.principal(), college, "ALL", physicsSection, null, 1, 2))).containsExactly(fine.enrollment());
        assertThat(students(service.list(tenant, head.principal(), college, "WARNING", null, null, 0, 25))).containsExactly(warning.enrollment());
        assertThat(students(service.list(tenant, head.principal(), college, "CRITICAL", null, "ABSENT_IN_A_ROW", 0, 25))).containsExactly(critical.enrollment());
        assertThat(students(service.list(tenant, head.principal(), college, null, null, "LOW_MARKS", 0, 25))).isEmpty();
        refused("INVALID_QUERY", () -> service.list(tenant, head.principal(), college, "x' OR 1=1", null, null, 0, 25));
        refused("INVALID_QUERY", () -> service.list(tenant, head.principal(), college, null, null, "nope", 0, 25));
        refused("INVALID_QUERY", () -> service.list(tenant, head.principal(), college, null, null, null, 0, 5000));
    }

    // ---------------------------------------------------------------- remarks and the family

    @Test
    void remarksAreForAssignedFlaggedStudentsAndTheFamilyReadsOnlySharedOnes() {
        Actor professor = teacher("PROFESSOR", college), stranger = teacher("PROFESSOR", college), hod = staff("HEAD_OF_DEPARTMENT", college, physicsDept),
                otherHod = staff("HEAD_OF_DEPARTMENT", college, artsDept), head = staff("PRINCIPAL_COLLEGE", college, null);
        teaches(professor, opticsOffering, physicsSection, null);
        teaches(stranger, poetryOffering, artsSection, null);
        Student s = student(college, collegeYear, physicsSection), other = student(college, collegeYear, physicsSection);
        mark(s, 1, 4, "ABSENT");
        mark(other, 1, 4, "PRESENT");
        calculate(college);
        asApplication();
        as(professor);
        remark(professor, s, "Private note", null);
        Map<String, Object> after = remark(professor, s, "  Please come to the extra class  ", true);
        assertThat(column(rows(after, "remarks"), "remark")).containsExactlyInAnyOrder("Private note", "Please come to the extra class");
        refused("VALIDATION_FAILED", () -> remark(professor, s, "   ", false));
        refused("VALIDATION_FAILED", () -> remark(professor, s, "x".repeat(1001), false));
        refused("STUDENT_NOT_AT_RISK", () -> remark(professor, other, "Fine", false));
        assertThatThrownBy(() -> inSavepoint(() -> jdbc.update("UPDATE app.risk_remark SET remark='changed' WHERE enrollment_id=?", s.enrollment()))).isNotNull();
        for (Actor outside : List.of(stranger, otherHod)) {
            as(outside);
            assertThatThrownBy(() -> remark(outside, s, "Not mine", false)).isInstanceOf(ResourceNotFoundException.class);
        }
        as(hod);
        remark(hod, s, "From the HOD", false);
        as(head);
        assertThat(service.student(tenant, head.principal(), college, s.enrollment())).containsEntry("canAddRemark", false).extracting("remarks").asInstanceOf(LIST).hasSize(3);
        denied(() -> remark(head, s, "Principals only read", false));

        as(s.login());
        Map<String, Object> mine = service.mine(tenant, s.login().principal());
        assertThat(mine).containsEntry("level", "CRITICAL").containsEntry("reasons", List.of("LOW_ATTENDANCE", "ABSENT_IN_A_ROW")).containsEntry("absentDaysInRow", 4);
        assertThat(column(rows(mine, "remarks"), "remark")).containsExactly("Please come to the extra class");
        assertThat(rows(mine, "remarks").get(0)).doesNotContainKey("sharedWithFamily");
        as(s.parent());
        assertThat(column(rows(service.child(tenant, s.parent().principal(), s.profile()), "remarks"), "remark")).containsExactly("Please come to the extra class");
        assertThatThrownBy(() -> service.child(tenant, s.parent().principal(), other.profile())).isInstanceOf(ResourceNotFoundException.class);
        denied(() -> service.mine(tenant, s.parent().principal()));

        asOwner();
        mark(s, 10, 60, "PRESENT");
        mark(s, 0, 0, "PRESENT");
        calculate(college);
        asApplication();
        as(s.login());
        assertThat(service.mine(tenant, s.login().principal())).as("cleared by itself, the remark stays").containsEntry("level", "NORMAL").containsEntry("reasons", List.of())
                .extracting("remarks").asInstanceOf(LIST).hasSize(1);
    }

    @Test
    void aSchoolStudentNeverSeesTheRiskButTheParentDoes() {
        Student s = student(school, schoolYear, sectionA);
        asApplication();
        as(s.login());
        denied(() -> service.mine(tenant, s.login().principal()));
        as(s.parent());
        assertThat(service.child(tenant, s.parent().principal(), s.profile())).as("not worked out yet").containsEntry("ready", false).containsEntry("reasons", List.of());
    }

    // ---------------------------------------------------------------- calls

    private int calculate(UUID institution) { return calculator.recalculate(tenant, institution, null, office); }

    private int sweep() { return job.sweep(tenant, office); }

    private int send() { return alerts.send(tenant, office); }

    private Map<String, Object> remark(Actor by, Student s, String text, Boolean share) {
        return service.addRemark(tenant, by.principal(), s.institution(), s.enrollment(), new RiskService.RemarkRequest(text, share));
    }

    private List<Object> seen(Actor who, UUID institution) {
        as(who);
        return students(service.list(tenant, who.principal(), institution, null, null, null, 0, 25));
    }

    private static List<Object> students(Map<String, Object> answer) { return column(rows(answer, "items"), "enrollmentId"); }

    private Map<String, Object> flag(Student s) {
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM app.risk_flag WHERE enrollment_id=?", s.enrollment());
        for (String count : List.of("absent_days_in_row", "missed_assignments_30d")) row.put(count, ((Number) row.get(count)).intValue());
        return row;
    }

    private String percent(Student s) { return jdbc.queryForObject("SELECT attendance_percent::text FROM app.risk_flag WHERE enrollment_id=?", String.class, s.enrollment()); }

    private List<Map<String, Object>> notifications() { return jdbc.queryForList("SELECT * FROM app.notification WHERE tenant_id=?", tenant); }

    private List<Object> told() { return column(notifications(), "recipient_user_id"); }

    private void refused(String code, Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessRuleViolationException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(code));
    }

    private void denied(Runnable call) { assertThatThrownBy(call::run).isInstanceOf(UnauthorizedException.class); }

    private void inSavepoint(Runnable call) {
        jdbc.execute("SAVEPOINT refused");
        try { call.run(); } finally { jdbc.execute("ROLLBACK TO SAVEPOINT refused"); }
    }

    private static List<Object> column(List<Map<String, Object>> rows, String name) { return rows.stream().map(row -> row.get(name)).toList(); }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Map<String, Object> answer, String name) { return (List<Map<String, Object>>) answer.get(name); }

    // ---------------------------------------------------------------- who is signed in

    private void as(Actor who) {
        TenantContext.set(tenant, IsolationMode.SHARED, null, "LIST", Set.of(school, college), who.role(), who.scope(), who.assignment(), false);
    }

    /** From here on the work is done with the rights of the application, not of the test login. */
    private void asApplication() {
        jdbc.execute("SET LOCAL ROLE edu_app");
        assertThat(jdbc.queryForObject("SELECT current_user::text", String.class)).isEqualTo("edu_app");
    }
    private void asOwner() { jdbc.execute("RESET ROLE"); }

    private Actor staff(String role, UUID institution, UUID department) {
        return person(role, UserType.STAFF, department == null ? ScopeType.INSTITUTION : ScopeType.DEPARTMENT, institution, department);
    }

    private Actor teacher(String role, UUID institution) { return staff(role, institution, null); }

    /** A user with one role, holding exactly the actions the reference data gives that role. */
    private Actor person(String role, UserType type, ScopeType scope, UUID institution, UUID department) {
        UUID user = UUID.randomUUID(), assignment = UUID.randomUUID(), staffAssignment = null;
        jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,?,?,?,'ACTIVE',?,?)",
                tenant, user, type.name(), role, user + "@example.test", office, office);
        jdbc.update("INSERT INTO app.user_role_assignment(tenant_id,user_role_assignment_id,user_account_id,role_definition_id,scope_type,institution_id,department_id,effective_from,created_by,updated_by) VALUES (?,?,?,?,?,?,?,now()-interval '1 day',?,?)",
                tenant, assignment, user, role(role), scope.name(), institution, department, office, office);
        if (type == UserType.STAFF && institution != null) {
            UUID profile = UUID.randomUUID();
            staffAssignment = UUID.randomUUID();
            jdbc.update("INSERT INTO app.staff_profile(tenant_id,staff_profile_id,user_account_id,staff_code,full_name,created_by,updated_by) VALUES (?,?,?,?,?,?,?)",
                    tenant, profile, user, "T-" + ++number, role, office, office);
            jdbc.update("INSERT INTO app.staff_assignment(tenant_id,staff_assignment_id,staff_profile_id,institution_id,department_id,designation,effective_from,created_by,updated_by) VALUES (?,?,?,?,?,'Staff',?,?,?)",
                    tenant, staffAssignment, profile, institution, department, today.minusMonths(6), office, office);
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
        jdbc.update("INSERT INTO app.role_action(tenant_id,role_action_id,role_definition_id,action_code,created_by,updated_by) SELECT DISTINCT ?::uuid,gen_random_uuid(),?::uuid,action_code,?::uuid,?::uuid FROM (SELECT DISTINCT action_code FROM ref.standard_role_action WHERE role_code=?) granted",
                tenant, id, office, office, code);
        return id;
    }

    // ---------------------------------------------------------------- data

    private void seed() {
        jdbc.queryForList("SELECT set_config('app.tenant_id',?,true),set_config('app.institution_scope','LIST',true),set_config('app.institution_ids',?,true)",
                tenant.toString(), school + "," + college);
        jdbc.update("INSERT INTO app.tenant_local(tenant_id,tenant_type) VALUES (?,'UNIVERSITY_GROUP')", tenant);
        jdbc.update("INSERT INTO app.user_account(tenant_id,user_account_id,user_type,display_name,email,status,created_by,updated_by) VALUES (?,?,'STAFF','Office',?,'ACTIVE',?,?)",
                tenant, office, office + "@example.test", office, office);
        institution(school, "SCHOOL");
        institution(college, "COLLEGE");
        lastYear = year(school, "Year before", today.minusMonths(20), "PLANNED");
        schoolYear = year(school, "Year now", today.minusMonths(6), "ACTIVE");
        collegeYear = year(college, "Year now", today.minusMonths(6), "ACTIVE");
        class8 = UUID.randomUUID();
        jdbc.update("INSERT INTO app.school_class(tenant_id,class_id,institution_id,display_order,class_name,student_login_enabled,created_by,updated_by) VALUES (?,?,?,8,'Class 8',true,?,?)",
                tenant, class8, school, office, office);
        sectionA = section(school, schoolYear, class8, null, "A");
        sectionB = section(school, schoolYear, class8, null, "B");
        oldSection = section(school, lastYear, class8, null, "A");
        maths = subject(school, "Maths");
        science = subject(school, "Science");
        mathsNow = offering(school, schoolYear, class8, null, maths);
        mathsLastYear = offering(school, lastYear, class8, null, maths);
        scienceNow = offering(school, schoolYear, class8, null, science);
        physicsDept = department("Physics");
        artsDept = department("Arts");
        semPhysics = semester(physicsDept, "Physics");
        semArts = semester(artsDept, "Arts");
        physicsSection = section(college, collegeYear, null, semPhysics, "P");
        artsSection = section(college, collegeYear, null, semArts, "Q");
        optics = subject(college, "Optics");
        poetry = subject(college, "Poetry");
        opticsOffering = offering(college, collegeYear, null, semPhysics, optics);
        poetryOffering = offering(college, collegeYear, null, semArts, poetry);
    }

    private void institution(UUID id, String type) {
        jdbc.update("INSERT INTO app.institution(tenant_id,institution_id,institution_type,institution_code,institution_name,status,created_by,updated_by) VALUES (?,?,?,?,?,'DRAFT',?,?)",
                tenant, id, type, type.substring(0, 3) + "01", type, office, office);
    }

    private UUID year(UUID institution, String label, LocalDate from, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.academic_session(tenant_id,academic_session_id,institution_id,session_label,start_date,end_date,academic_year,status,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                tenant, id, institution, label, from, from.plusMonths(11), from.getYear(), status, office, office);
        return id;
    }

    private UUID section(UUID institution, UUID year, UUID schoolClass, UUID semester, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.section(tenant_id,section_id,institution_id,academic_session_id,class_id,semester_id,section_name,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?)",
                tenant, id, institution, year, schoolClass, semester, name, office, office);
        return id;
    }

    private UUID subject(UUID institution, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.subject(tenant_id,subject_id,institution_id,subject_code,subject_name,created_by,updated_by) VALUES (?,?,?,?,?,?,?)",
                tenant, id, institution, name.toUpperCase(), name, office, office);
        return id;
    }

    private UUID offering(UUID institution, UUID year, UUID schoolClass, UUID semester, UUID subject) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.course_offering(tenant_id,course_offering_id,institution_id,academic_session_id,class_id,semester_id,subject_id,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?)",
                tenant, id, institution, year, schoolClass, semester, subject, office, office);
        return id;
    }

    private UUID department(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.department(tenant_id,department_id,institution_id,department_code,department_name,created_by,updated_by) VALUES (?,?,?,?,?,?,?)",
                tenant, id, college, name.toUpperCase(), name, office, office);
        return id;
    }

    private UUID semester(UUID department, String name) {
        UUID program = UUID.randomUUID(), programYear = UUID.randomUUID(), id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.program(tenant_id,program_id,institution_id,department_id,program_code,program_name,duration_years,created_by,updated_by) VALUES (?,?,?,?,?,?,3,?,?)",
                tenant, program, college, department, "BSC-" + name.toUpperCase(), "BSc " + name, office, office);
        jdbc.update("INSERT INTO app.program_year(tenant_id,program_year_id,institution_id,program_id,year_number,label,created_by,updated_by) VALUES (?,?,?,?,1,'Year 1',?,?)",
                tenant, programYear, college, program, office, office);
        jdbc.update("INSERT INTO app.semester(tenant_id,semester_id,institution_id,program_year_id,semester_number,label,created_by,updated_by) VALUES (?,?,?,?,1,'Semester 1',?,?)",
                tenant, id, college, programYear, office, office);
        return id;
    }

    /** A current student with an own login and one linked parent. */
    private Student student(UUID institution, UUID year, UUID section) {
        String level = institution.equals(school) ? "SCHOOL" : "COLLEGE";
        Actor login = person("STUDENT_" + level, UserType.STUDENT, ScopeType.INSTITUTION, institution, null);
        Actor parent = person("PARENT_" + level, UserType.GUARDIAN, ScopeType.INSTITUTION, institution, null);
        UUID profile = UUID.randomUUID(), enrollment = UUID.randomUUID(), guardian = UUID.randomUUID();
        jdbc.update("INSERT INTO app.student_profile(tenant_id,student_profile_id,institution_id,user_account_id,student_code,full_name,created_by,updated_by) VALUES (?,?,?,?,?,'Student',?,?)",
                tenant, profile, institution, login.user(), "S-" + ++number, office, office);
        jdbc.update("INSERT INTO app.student_enrollment(tenant_id,enrollment_id,student_profile_id,institution_id,academic_session_id,section_id,started_on,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?)",
                tenant, enrollment, profile, institution, year, section, today.minusMonths(5), office, office);
        jdbc.update("INSERT INTO app.guardian_profile(tenant_id,guardian_profile_id,user_account_id,full_name,mobile,created_by,updated_by) VALUES (?,?,?,'Parent',?,?,?)",
                tenant, guardian, parent.user(), "+9198765" + String.format("%05d", ++number), office, office);
        jdbc.update("INSERT INTO app.student_guardian_link(tenant_id,student_guardian_link_id,student_profile_id,guardian_profile_id,relationship,is_primary,status,created_by,updated_by) VALUES (?,?,?,?,'MOTHER',true,'ACTIVE',?,?)",
                tenant, UUID.randomUUID(), profile, guardian, office, office);
        return new Student(profile, enrollment, login, parent, institution, section);
    }

    private UUID teaches(Actor who, UUID offering, UUID section, UUID group) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.subject_allocation(tenant_id,subject_allocation_id,institution_id,course_offering_id,section_id,subject_group_id,staff_assignment_id,created_by,updated_by) SELECT ?,?,institution_id,course_offering_id,?,?,?,?,? FROM app.course_offering WHERE course_offering_id=?",
                tenant, id, section, group, who.staffAssignment(), office, office, offering);
        return id;
    }

    private UUID group(UUID offering, String name, UUID institution) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.subject_group(tenant_id,subject_group_id,institution_id,course_offering_id,group_name,created_by,updated_by) VALUES (?,?,?,?,?,?,?)",
                tenant, id, institution, offering, name, office, office);
        return id;
    }

    private void member(UUID group, Student student, UUID institution) {
        jdbc.update("INSERT INTO app.subject_group_member(tenant_id,subject_group_member_id,institution_id,subject_group_id,enrollment_id,created_by,updated_by) VALUES (?,?,?,?,?,?,?)",
                tenant, UUID.randomUUID(), institution, group, student.enrollment(), office, office);
    }

    private UUID file(Actor by, UUID institution, String purpose, String scan) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.file_object(tenant_id,file_id,institution_id,purpose,storage_key,original_filename,content_type,size_bytes,sha256,scan_status,status,uploaded_by,created_by,updated_by) VALUES (?,?,?,?,'key','notes.pdf','application/pdf',10,?,?,'ACTIVE',?,?,?)",
                tenant, id, institution, purpose, "a".repeat(64), scan, by.user(), office, office);
        return id;
    }

    private UUID assignment(Actor by, UUID institution, UUID offering, UUID section, String status, int dueInDays) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.assignment(tenant_id,assignment_id,institution_id,section_id,course_offering_id,teacher_user_id,title,max_marks,due_at,status,created_by,updated_by) VALUES (?,?,?,?,?,?,'Work',10,?,?,?,?)",
                tenant, id, institution, section, offering, by.user(), OffsetDateTime.now().plusDays(dueInDays), status, office, office);
        return id;
    }

    private void submission(UUID work, Student student, String status) {
        UUID file = file(student.login(), student.institution(), "ASSIGNMENT_SUBMISSION", "CLEAN");
        jdbc.update("INSERT INTO app.assignment_submission(tenant_id,submission_id,assignment_id,student_profile_id,file_id,file_sha256,is_late,status,created_by,updated_by) VALUES (?,?,?,?,?,?,false,?,?,?)",
                tenant, UUID.randomUUID(), work, student.profile(), file, "a".repeat(64), status, office, office);
    }

    private void mentors(Actor who, UUID section, UUID institution) {
        jdbc.update("INSERT INTO app.mentor_assignment(tenant_id,mentor_assignment_id,institution_id,section_id,staff_assignment_id,effective_from,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)",
                tenant, UUID.randomUUID(), institution, section, who.staffAssignment(), today.minusMonths(1), office, office);
    }

    /** A weekly off that is valid for this one date only. */
    private void weeklyOff(UUID institution, LocalDate day) {
        jdbc.update("INSERT INTO app.weekly_off_rule(tenant_id,weekly_off_rule_id,institution_id,day_of_week,occurrence,day_type,effective_from,effective_to,created_by,updated_by) VALUES (?,?,?,?,'ALL','OFF',?,?,?,?)",
                tenant, UUID.randomUUID(), institution, day.getDayOfWeek().getValue(), day, day, office, office);
    }

    /** Registers and marks need timetables and approvals of other features; only the rows matter here, so those checks are skipped. */
    private void direct(Runnable write) {
        jdbc.execute("SET LOCAL session_replication_role = replica");
        write.run();
        jdbc.execute("SET LOCAL session_replication_role = origin");
    }

    /** One submitted register per day, from so many days ago up to so many days ago. */
    private void mark(Student s, int fromDaysAgo, int toDaysAgo, String status) {
        for (int day = fromDaysAgo; day <= toDaysAgo; day++) register(s, today.minusDays(day), status, "HELD", true);
    }

    private UUID register(Student s, LocalDate day, String status, String held, boolean submitted) {
        return entry(session(s.section(), s.institution(), day, held, submitted), s, status);
    }

    private UUID session(UUID section, UUID institution, LocalDate day, String held, boolean submitted) {
        UUID id = UUID.randomUUID();
        direct(() -> jdbc.update("INSERT INTO app.attendance_session(tenant_id,attendance_session_id,institution_id,section_id,timetable_slot_id,session_kind,attendance_date,academic_year,held_status,submitted_at,marked_by_user_id,marked_as,created_by,updated_by) VALUES (?,?,?,?,gen_random_uuid(),'PERIOD',?,?,?,CASE WHEN ? THEN now() END,?,'ASSIGNED',?,?)",
                tenant, id, institution, section, day, today.getYear(), held, submitted, office, office, office));
        return id;
    }

    private UUID entry(UUID session, Student s, String status) {
        UUID id = UUID.randomUUID();
        direct(() -> jdbc.update("INSERT INTO app.attendance_entry(tenant_id,attendance_entry_id,institution_id,attendance_session_id,enrollment_id,academic_year,status,recorded_by_user_id,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                tenant, id, s.institution(), session, s.enrollment(), today.getYear(), status, office, office, office));
        return id;
    }

    private void correct(UUID entry, String from, String to) {
        UUID request = UUID.randomUUID();
        direct(() -> {
            jdbc.update("INSERT INTO app.attendance_correction_request(tenant_id,attendance_correction_request_id,institution_id,attendance_session_id,requested_by_user_id,reason,approval_request_id,status,applied_at,created_by,updated_by) SELECT ?,?,institution_id,attendance_session_id,?,'Wrong mark',gen_random_uuid(),'APPROVED',now(),?,? FROM app.attendance_entry WHERE attendance_entry_id=?",
                    tenant, request, office, office, office, entry);
            jdbc.update("INSERT INTO app.attendance_correction(tenant_id,attendance_correction_id,institution_id,attendance_correction_request_id,attendance_entry_id,academic_year,old_status,new_status,created_by,updated_by) SELECT ?,?,institution_id,?,attendance_entry_id,academic_year,?,?,?,? FROM app.attendance_entry WHERE attendance_entry_id=?",
                    tenant, UUID.randomUUID(), request, from, to, office, office, entry);
        });
    }

    /** Pretends that everything so far was written long ago, so the next sweep must find only what the test adds. */
    private void backdate() {
        direct(() -> {
            for (String table : List.of("student_enrollment", "attendance_entry", "attendance_session", "assignment")) {
                jdbc.update("UPDATE app." + table + " SET created_at=now()-interval '9 days', updated_at=now()-interval '9 days' WHERE tenant_id=?", tenant);
            }
        });
    }

    private UUID cycle(UUID institution, UUID year, UUID semester, LocalDate from) {
        UUID id = UUID.randomUUID();
        direct(() -> jdbc.update("INSERT INTO app.exam_cycle(tenant_id,exam_cycle_id,institution_id,academic_session_id,semester_id,cycle_name,cycle_type,start_date,end_date,status,created_by,updated_by) VALUES (?,?,?,?,?,?,'INTERNAL',?,?,'COMPLETED',?,?)",
                tenant, id, institution, year, semester, "Test " + ++number, from, from.plusDays(10), office, office));
        return id;
    }

    /** Pass mark 35 of 100. */
    private UUID paper(UUID cycle, UUID offering, LocalDate day) {
        UUID id = UUID.randomUUID();
        direct(() -> jdbc.update("INSERT INTO app.exam_schedule(tenant_id,exam_schedule_id,exam_cycle_id,course_offering_id,exam_date,start_time,end_time,max_marks,pass_marks,created_by,updated_by) VALUES (?,?,?,?,?,'10:00','12:00',100,35,?,?)",
                tenant, id, cycle, offering, day, office, office));
        return id;
    }

    private void examMark(UUID paper, Student s, Integer marks, boolean absent) {
        direct(() -> jdbc.update("INSERT INTO app.exam_mark(tenant_id,exam_mark_id,exam_schedule_id,student_profile_id,marks_obtained,is_absent,course_teacher_user_id,status,created_by,updated_by) VALUES (?,?,?,?,?,?,?,'APPROVED',?,?)",
                tenant, UUID.randomUUID(), paper, s.profile(), marks, absent, office, office, office));
    }

    private UUID publish(UUID cycle, UUID institution, UUID section) {
        UUID id = UUID.randomUUID();
        direct(() -> jdbc.update("INSERT INTO app.result_publication(tenant_id,result_publication_id,institution_id,exam_cycle_id,section_id,published_by_user_id,published_active_role,publisher_basis,created_by,updated_by) VALUES (?,?,?,?,?,?,'SCHOOL_ADMIN','SCHOOL_ADMIN',?,?)",
                tenant, id, institution, cycle, section, office, office, office));
        return id;
    }

    private void homework(UUID work, Student s, String status) {
        jdbc.update("INSERT INTO app.homework_status(tenant_id,homework_status_id,institution_id,assignment_id,enrollment_id,status,marked_by,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?)",
                tenant, UUID.randomUUID(), s.institution(), work, s.enrollment(), status, office, office, office);
    }

    private StudentProfile linkedChild(UUID parent, UUID student) {
        List<StudentProfile> found = jdbc.query("""
                SELECT sp.student_profile_id, sp.institution_id FROM app.student_guardian_link l
                  JOIN app.guardian_profile g ON g.tenant_id=l.tenant_id AND g.guardian_profile_id=l.guardian_profile_id
                  JOIN app.student_profile sp ON sp.tenant_id=l.tenant_id AND sp.student_profile_id=l.student_profile_id
                 WHERE l.tenant_id=? AND g.user_account_id=? AND l.student_profile_id=? AND l.status='ACTIVE'
                """, (rs, n) -> {
            StudentProfile p = new StudentProfile();
            p.setTenantId(tenant);
            p.setStudentProfileId(rs.getObject(1, UUID.class));
            p.setInstitutionId(rs.getObject(2, UUID.class));
            return p;
        }, tenant, parent, student);
        if (found.isEmpty()) throw new ResourceNotFoundException("not linked");
        return found.get(0);
    }

    private UserNotificationRepository notificationRows() {
        UserNotificationRepository rows = mock(UserNotificationRepository.class);
        when(rows.findFirstByIdTenantIdAndDedupeKey(any(), anyString())).thenAnswer(c -> jdbc.queryForObject(
                "SELECT count(*) FROM app.notification WHERE tenant_id=? AND dedupe_key=?", Integer.class, c.getArgument(0), c.getArgument(1)) > 0
                ? Optional.of(mock(UserNotification.class)) : Optional.empty());
        when(rows.save(any())).thenAnswer(c -> {
            UserNotification n = c.getArgument(0);
            jdbc.update("INSERT INTO app.notification(tenant_id,notification_id,recipient_user_id,institution_id,trigger_code,title,body,entity_type,entity_id,priority_class,dedupe_key,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    tenant, n.getId().getNotificationId(), n.getRecipientUserId(), n.getInstitutionId(), n.getTriggerCode(), n.getTitle(), n.getBody(), n.getEntityType(),
                    n.getEntityId(), n.getPriorityClass(), n.getDedupeKey(), office, office);
            return n;
        });
        return rows;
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
