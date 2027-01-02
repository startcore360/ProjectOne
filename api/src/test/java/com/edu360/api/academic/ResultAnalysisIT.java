package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.time.LocalDate;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.guardian.GuardianChildReadGuard;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
import com.edu360.api.identity.UserType;
import com.edu360.api.learning.LearningAccess;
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
import com.edu360.api.student.TeacherSectionAccess;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;

/**
 * Results analysis and the hall ticket status of the student and parent exam list, on a real Postgres, as the
 * application role edu_app with row security on. One transaction that is rolled back.
 * Run: set EDU360_T10_JDBC_URL, _USER and _PASSWORD, then mvnw -Dtest=ResultAnalysisIT test
 */
@EnabledIfEnvironmentVariable(named = "EDU360_T10_JDBC_URL", matches = ".+")
class ResultAnalysisIT {
    private final UUID tenant = UUID.randomUUID(), office = UUID.randomUUID();
    private final UUID school = UUID.randomUUID(), college = UUID.randomUUID();
    private final LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
    private Connection connection;
    private JdbcTemplate jdbc;
    private ResultAnalysisService analysis;
    private RolePortalReadController portal;
    private int number;

    private UUID schoolYear, collegeYear, class8, sectionA, sectionB, mathsNow, scienceNow;
    private UUID physicsDept, artsDept, semPhysics, semArts, physicsSection, opticsOffering;

    private record Actor(UUID user, TenantPrincipal principal, String role, UUID assignment, ScopeType scope, UUID staffAssignment) {}
    private record Student(UUID profile, UUID enrollment, Actor login, Actor parent, UUID institution) {}

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection(System.getenv("EDU360_T10_JDBC_URL"),
                System.getenv("EDU360_T10_JDBC_USER"), System.getenv("EDU360_T10_JDBC_PASSWORD"));
        connection.setAutoCommit(false);
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        PermissionEvaluatorService permissions = evaluator();
        analysis = new ResultAnalysisService(jdbc, new LearningAccess(jdbc, permissions), new TeacherSectionAccess(jdbc));
        StudentProfileRepository students = mock(StudentProfileRepository.class);
        when(students.findByTenantIdAndUserAccountId(any(), any())).thenAnswer(c -> profile("user_account_id", c.getArgument(1)));
        GuardianChildReadGuard guard = mock(GuardianChildReadGuard.class);
        when(guard.requireActiveGuardianChild(any(), any(), any())).thenAnswer(c -> profile("student_profile_id", c.getArgument(2)).orElseThrow());
        portal = new RolePortalReadController(jdbc, permissions, students, guard);
        seed();
    }

    @AfterEach
    void undoEverything() throws Exception {
        TenantContext.clear();
        connection.rollback();
        connection.close();
    }

    // ---------------------------------------------------------------- results analysis

    @Test
    void onlyPublishedResultsAreCountedAndAbsentIsZero() {
        Actor principal = staff("SCHOOL_PRINCIPAL", school, null);
        Student one = student(school, schoolYear, sectionA), two = student(school, schoolYear, sectionA), inB = student(school, schoolYear, sectionB);
        gradingScheme(school);
        UUID cycle = cycle(school, schoolYear, null, "Half yearly", today.minusDays(30), "COMPLETED");
        UUID mathsPaper = paper(cycle, mathsNow, today.minusDays(29)), sciencePaper = paper(cycle, scienceNow, today.minusDays(28));
        mark(mathsPaper, one, 80, "APPROVED");
        mark(sciencePaper, one, 60, "APPROVED");
        mark(mathsPaper, two, 40, "APPROVED");
        mark(sciencePaper, two, null, "APPROVED");
        mark(mathsPaper, inB, 100, "APPROVED");
        publish(cycle, school, sectionA, "PUBLISHED");
        UUID unpublished = cycle(school, schoolYear, null, "Draft", today.minusDays(10), "COMPLETED");
        mark(paper(unpublished, mathsNow, today.minusDays(9)), one, 5, "APPROVED");
        UUID withdrawn = cycle(school, schoolYear, null, "Withdrawn", today.minusDays(8), "COMPLETED");
        mark(paper(withdrawn, mathsNow, today.minusDays(7)), one, 5, "APPROVED");
        publish(withdrawn, school, sectionA, "WITHDRAWN");
        asApplication();
        as(principal);

        Map<String, Object> answer = analysis.analysis(tenant, principal.principal(), school, null, null);
        assertThat(answer).containsEntry("examCycleId", cycle).containsEntry("limited", false);
        assertThat(rows(answer, "exams")).extracting(row -> row.get("examName")).containsExactly("Half yearly");
        assertThat(rows(answer, "classOptions")).extracting(row -> row.get("classLabel") + " " + row.get("published"))
                .containsExactly("Class 8 A true", "Class 8 B false");
        Map<String, Object> summary = summary(answer);
        assertThat(summary).containsEntry("students", 2).containsEntry("absent", 1L);
        number(summary, "passPercent", "50");
        number(summary, "average", "45");
        number(summary, "highest", "70");
        number(summary, "lowest", "20");
        assertThat(rows(summary, "grades")).extracting(row -> row.get("grade") + ":" + row.get("students")).containsExactly("A:1", "F:1");
        assertThat(rows(answer, "subjects")).extracting(row -> row.get("subjectName")).containsExactly("Maths", "Science");
        Map<String, Object> sciences = rows(answer, "subjects").get(1);
        assertThat(sciences).containsEntry("students", 2).containsEntry("absent", 1L);
        number(sciences, "average", "30");
        number(sciences, "lowest", "0");
        assertThat(rows(sciences, "grades")).extracting(row -> row.get("grade")).containsExactly("A");
        assertThat(rows(answer, "classes")).singleElement().satisfies(row -> assertThat(row).containsEntry("classLabel", "Class 8 A"));

        assertThat(analysis.analysis(tenant, principal.principal(), school, cycle, sectionB).get("summary")).isNull();
        for (UUID hidden : List.of(unpublished, withdrawn)) {
            assertThatThrownBy(() -> analysis.analysis(tenant, principal.principal(), school, hidden, null))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
        denied(() -> analysis.analysis(tenant, principal.principal(), college, null, null));
        as(one.login());
        denied(() -> analysis.analysis(tenant, one.login().principal(), school, null, null));
    }

    @Test
    void aTeacherSeesOnlyWhatTheyTeachAndAClassTeacherTheOwnClass() {
        Actor subjectTeacher = staff("SUBJECT_TEACHER", school, null), stranger = staff("SUBJECT_TEACHER", school, null);
        Actor classTeacher = staff("CLASS_TEACHER", school, null);
        teaches(subjectTeacher, mathsNow, sectionA, null);
        teaches(classTeacher, scienceNow, sectionB, null);
        jdbc.update("UPDATE app.section SET class_teacher_user_id=? WHERE section_id=?", classTeacher.user(), sectionA);
        Student inA = student(school, schoolYear, sectionA), inB = student(school, schoolYear, sectionB);
        UUID cycle = cycle(school, schoolYear, null, "Half yearly", today.minusDays(30), "COMPLETED");
        UUID mathsPaper = paper(cycle, mathsNow, today.minusDays(29)), sciencePaper = paper(cycle, scienceNow, today.minusDays(28));
        for (Student s : List.of(inA, inB)) {
            mark(mathsPaper, s, 80, "APPROVED");
            mark(sciencePaper, s, 50, "APPROVED");
        }
        publish(cycle, school, null, "PUBLISHED");
        asApplication();

        as(subjectTeacher);
        Map<String, Object> own = analysis.analysis(tenant, subjectTeacher.principal(), school, null, null);
        assertThat(own).containsEntry("limited", true);
        assertThat(rows(own, "subjects")).extracting(row -> row.get("subjectName")).containsExactly("Maths");
        assertThat(rows(own, "classes")).extracting(row -> row.get("classLabel")).containsExactly("Class 8 A");
        number(summary(own), "average", "80");
        assertThat(analysis.analysis(tenant, subjectTeacher.principal(), school, cycle, sectionB).get("summary")).isNull();

        as(classTeacher);
        Map<String, Object> mine = analysis.analysis(tenant, classTeacher.principal(), school, null, null);
        assertThat(rows(mine, "classes")).extracting(row -> row.get("classLabel") + " " + row.get("average"))
                .containsExactly("Class 8 A 65.00", "Class 8 B 50.00");
        assertThat(rows(mine, "subjects")).extracting(row -> row.get("subjectName") + " " + row.get("students"))
                .containsExactly("Maths 1", "Science 2");

        as(stranger);
        Map<String, Object> nothing = analysis.analysis(tenant, stranger.principal(), school, null, null);
        assertThat(nothing.get("summary")).isNull();
        assertThat(rows(nothing, "classOptions")).isEmpty();
    }

    @Test
    void aDepartmentSeesItsOwnSubjectsAndATenantWideRoleChoosesTheCollege() {
        Actor hod = staff("HEAD_OF_DEPARTMENT", college, physicsDept), otherHod = staff("HEAD_OF_DEPARTMENT", college, artsDept);
        Actor controller = person("CONTROLLER_OF_EXAMINATIONS", UserType.STAFF, ScopeType.TENANT, null, null);
        Student one = student(college, collegeYear, physicsSection);
        UUID cycle = cycle(college, collegeYear, semPhysics, "Semester end", today.minusDays(30), "COMPLETED");
        mark(paper(cycle, opticsOffering, today.minusDays(29)), one, 90, "APPROVED");
        publish(cycle, college, physicsSection, "PUBLISHED");
        asApplication();

        as(hod);
        Map<String, Object> answer = analysis.analysis(tenant, hod.principal(), college, null, null);
        assertThat(answer).containsEntry("limited", true);
        assertThat(rows(answer, "classes")).extracting(row -> row.get("classLabel")).containsExactly("BSc Physics - Semester 1 P");
        as(otherHod);
        assertThat(analysis.analysis(tenant, otherHod.principal(), college, null, null).get("summary")).isNull();
        as(controller);
        number(summary(analysis.analysis(tenant, controller.principal(), college, cycle, null)), "highest", "90");
    }

    // ---------------------------------------------------------------- hall ticket status of the exam list

    @Test
    void theFamilySeesHowTheHallTicketStandsForEachExam() {
        jdbc.update("UPDATE app.school_class SET student_login_enabled=true WHERE class_id=?", class8);
        Student s = student(school, schoolYear, sectionA), other = student(school, schoolYear, sectionA);
        UUID none = exam("A none", 1), ready = exam("B ready", 2), attendance = exam("C attendance", 3),
                fees = exam("D fees", 4), released = exam("E released", 5);
        ticket(none, other, false, "FEE_DUES");
        ticket(ready, s, true, "ELIGIBLE");
        ticket(attendance, s, false, "ATTENDANCE_SHORTAGE");
        ticket(fees, s, false, "FEE_DUES");
        UUID override = ticket(released, s, true, "ELIGIBLE");
        jdbc.update("INSERT INTO app.hall_ticket_override(tenant_id,hall_ticket_override_id,institution_id,hall_ticket_id,reason,overridden_by_user_id,created_by) VALUES (?,?,?,?,'Family asked',?,?)",
                tenant, UUID.randomUUID(), school, override, office, office);
        asApplication();

        as(s.login());
        List<Map<String, Object>> own = portal.studentExams(tenant, auth(s.login())).getBody();
        assertThat(own).extracting(row -> row.get("hall_ticket_status"))
                .containsExactly("NOT_MADE", "READY", "HELD", "HELD", "RELEASED");
        assertThat(own).extracting(row -> row.get("hall_ticket_note")).containsExactly(
                null, null, "Attendance is below the required level.", "Some fees are overdue.", null);
        assertThat(own).allSatisfy(row -> assertThat(row).doesNotContainKey("hall_ticket_reason"));

        as(s.parent());
        assertThat(portal.guardianExams(tenant, s.profile(), auth(s.parent())).getBody()).isEqualTo(own);
        asOwner();
        jdbc.update("UPDATE app.student_guardian_link SET is_primary=false WHERE student_profile_id=?", s.profile());
        asApplication();
        assertThat(portal.guardianExams(tenant, s.profile(), auth(s.parent())).getBody())
                .extracting(row -> row.get("hall_ticket_note")).containsExactly(
                        null, null, "Attendance is below the required level.", "Please ask the office for the reason.", null);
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
        schoolYear = year(school, "Year now", today.minusMonths(6), "ACTIVE");
        collegeYear = year(college, "Year now", today.minusMonths(6), "ACTIVE");
        class8 = UUID.randomUUID();
        jdbc.update("INSERT INTO app.school_class(tenant_id,class_id,institution_id,display_order,class_name,student_login_enabled,created_by,updated_by) VALUES (?,?,?,8,'Class 8',true,?,?)",
                tenant, class8, school, office, office);
        sectionA = section(school, schoolYear, class8, null, "A");
        sectionB = section(school, schoolYear, class8, null, "B");
        mathsNow = offering(school, schoolYear, class8, null, subject(school, "Maths"));
        scienceNow = offering(school, schoolYear, class8, null, subject(school, "Science"));
        physicsDept = department("Physics");
        artsDept = department("Arts");
        semPhysics = semester(physicsDept, "Physics");
        semArts = semester(artsDept, "Arts");
        physicsSection = section(college, collegeYear, null, semPhysics, "P");
        opticsOffering = offering(college, collegeYear, null, semPhysics, subject(college, "Optics"));
    }

    private UUID cycle(UUID institution, UUID year, UUID semester, String name, LocalDate from, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.exam_cycle(tenant_id,exam_cycle_id,institution_id,academic_session_id,semester_id,cycle_name,cycle_type,start_date,end_date,status,created_by,updated_by) VALUES (?,?,?,?,?,?,'INTERNAL',?,?,?,?,?)",
                tenant, id, institution, year, semester, name, from, from.plusDays(5), status, office, office);
        return id;
    }

    private UUID paper(UUID cycle, UUID offering, LocalDate day) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.exam_schedule(tenant_id,exam_schedule_id,exam_cycle_id,course_offering_id,exam_date,start_time,end_time,max_marks,pass_marks,created_by,updated_by) VALUES (?,?,?,?,?,'09:00','11:00',100,35,?,?)",
                tenant, id, cycle, offering, day, office, office);
        return id;
    }

    /** An approved timetable with one Maths paper in {@code days} days. */
    private UUID exam(String name, int days) {
        UUID cycle = cycle(school, schoolYear, null, name, today.plusDays(days), "SCHEDULED");
        paper(cycle, mathsNow, today.plusDays(days));
        return cycle;
    }

    /** {@code marks} null means absent. The moderation steps of other features are skipped: only the row matters. */
    private void mark(UUID paper, Student student, Integer marks, String status) {
        jdbc.execute("SET LOCAL session_replication_role = replica");
        jdbc.update("INSERT INTO app.exam_mark(tenant_id,exam_mark_id,exam_schedule_id,student_profile_id,marks_obtained,is_absent,course_teacher_user_id,status,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                tenant, UUID.randomUUID(), paper, student.profile(), marks, marks == null, office, status, office, office);
        jdbc.execute("SET LOCAL session_replication_role = origin");
    }

    private void publish(UUID cycle, UUID institution, UUID section, String status) {
        jdbc.execute("SET LOCAL session_replication_role = replica");
        jdbc.update("INSERT INTO app.result_publication(tenant_id,result_publication_id,institution_id,exam_cycle_id,section_id,status,published_at,published_by_user_id,published_active_role,publisher_basis,withdrawal_request_id,withdrawn_at,created_by,updated_by) VALUES (?,?,?,?,?,?,now(),?,'SCHOOL_PRINCIPAL','SCHOOL_PRINCIPAL',?,CASE WHEN ? THEN now() END,?,?)",
                tenant, UUID.randomUUID(), institution, cycle, section, status, office,
                "WITHDRAWN".equals(status) ? UUID.randomUUID() : null, "WITHDRAWN".equals(status), office, office);
        jdbc.execute("SET LOCAL session_replication_role = origin");
    }

    private void gradingScheme(UUID institution) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.grading_scheme_version(tenant_id,grading_scheme_version_id,institution_id,scheme_name,version_no,status,effective_from,created_by,updated_by) VALUES (?,?,?,'Scale',1,'DRAFT',?,?,?)",
                tenant, id, institution, today.minusYears(1), office, office);
        for (Object[] band : new Object[][] {{"F", 0}, {"B", 35}, {"A", 60}}) {
            jdbc.update("INSERT INTO app.grade_band(tenant_id,grade_band_id,grading_scheme_version_id,grade_label,lower_percent,grade_points,created_by,updated_by) VALUES (?,?,?,?,?,1,?,?)",
                    tenant, UUID.randomUUID(), id, band[0], band[1], office, office);
        }
        jdbc.update("UPDATE app.grading_scheme_version SET status='ACTIVE' WHERE tenant_id=? AND grading_scheme_version_id=?", tenant, id);
    }

    private UUID ticket(UUID cycle, Student student, boolean eligible, String reason) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.hall_ticket(tenant_id,hall_ticket_id,exam_cycle_id,student_profile_id,ticket_number,is_eligible,ineligible_reason,qr_code_hash,issued_at,created_by) VALUES (?,?,?,?,?,?,?,?,CASE WHEN ? THEN now() END,?)",
                tenant, id, cycle, student.profile(), "HT-" + ++number, eligible, reason, "a".repeat(64), eligible, office);
        return id;
    }

    private static Map<String, Object> summary(Map<String, Object> answer) {
        @SuppressWarnings("unchecked")
        Map<String, Object> summary = (Map<String, Object>) answer.get("summary");
        assertThat(summary).isNotNull();
        return summary;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Map<String, Object> answer, String name) { return (List<Map<String, Object>>) answer.get(name); }

    private static void number(Map<String, Object> row, String key, String expected) {
        assertThat((BigDecimal) row.get(key)).isEqualByComparingTo(expected);
    }

    private void asOwner() { jdbc.execute("RESET ROLE"); }

    // ---------------------------------------------------------------- people, structure and permissions (as LearningFeaturesIT)

    private void denied(Runnable call) { assertThatThrownBy(call::run).isInstanceOf(UnauthorizedException.class); }

    private static Authentication auth(Actor who) { return new UsernamePasswordAuthenticationToken(who.principal(), null, List.of()); }

    private void as(Actor who) {
        TenantContext.set(tenant, IsolationMode.SHARED, null, "LIST", Set.of(school, college), who.role(), who.scope(), who.assignment(), false);
    }

    /** From here on the work is done with the rights of the application, not of the test login. */
    private void asApplication() {
        jdbc.execute("SET LOCAL ROLE edu_app");
        assertThat(jdbc.queryForObject("SELECT current_user::text", String.class)).isEqualTo("edu_app");
    }

    private Actor staff(String role, UUID institution, UUID department) {
        return person(role, UserType.STAFF, department == null ? ScopeType.INSTITUTION : ScopeType.DEPARTMENT, institution, department);
    }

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
        return new Student(profile, enrollment, login, parent, institution);
    }

    private UUID teaches(Actor who, UUID offering, UUID section, UUID group) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.subject_allocation(tenant_id,subject_allocation_id,institution_id,course_offering_id,section_id,subject_group_id,staff_assignment_id,created_by,updated_by) SELECT ?,?,institution_id,course_offering_id,?,?,?,?,? FROM app.course_offering WHERE course_offering_id=?",
                tenant, id, section, group, who.staffAssignment(), office, office, offering);
        return id;
    }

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

    private Optional<StudentProfile> profile(String column, UUID value) {
        return jdbc.query("SELECT student_profile_id,institution_id,user_account_id,status FROM app.student_profile WHERE tenant_id=? AND " + column + "=?", (rs, n) -> {
            StudentProfile p = new StudentProfile();
            p.setTenantId(tenant);
            p.setStudentProfileId(rs.getObject(1, UUID.class));
            p.setInstitutionId(rs.getObject(2, UUID.class));
            p.setUserAccountId(rs.getObject(3, UUID.class));
            p.setStatus(rs.getString(4));
            return p;
        }, tenant, value).stream().findFirst();
    }
}
