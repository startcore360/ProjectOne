package com.edu360.api.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;

import com.edu360.api.academic.CreateSubjectAllocationRequest;
import com.edu360.api.academic.SubjectAllocation;
import com.edu360.api.academic.SubjectAllocationId;
import com.edu360.api.academic.SubjectAllocationRepository;
import com.edu360.api.academic.SubjectAllocationService;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.files.FileContentInspector;
import com.edu360.api.files.FileObject;
import com.edu360.api.files.FileObjectId;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.FileScanner;
import com.edu360.api.files.FileService;
import com.edu360.api.files.JdbcFileAccessPolicy;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.guardian.GuardianChildReadGuard;
import com.edu360.api.identity.StudentProfile;
import com.edu360.api.identity.StudentProfileRepository;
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
import com.edu360.api.student.TeacherSectionAccess;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;

/**
 * Study material, syllabus, subject groups, homework status, the student portal reads and the file rules behind them,
 * on a real Postgres, for one school and one college.
 *
 * The test data is written by the login user, then every service call runs as the application role edu_app with row
 * security on. Permissions are not mocked: the real evaluator reads the grants that the reference data gives each role.
 * All of it is one transaction that is rolled back.
 * Run: set EDU360_T10_JDBC_URL, _USER and _PASSWORD (a superuser of a database with all migrations), then
 * mvnw -Dtest=LearningFeaturesIT test
 */
@EnabledIfEnvironmentVariable(named = "EDU360_T10_JDBC_URL", matches = ".+")
class LearningFeaturesIT {
    private final UUID tenant = UUID.randomUUID(), office = UUID.randomUUID();
    private final UUID school = UUID.randomUUID(), college = UUID.randomUUID();
    private final LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
    private Connection connection;
    private JdbcTemplate jdbc;
    private StudyMaterialService materials;
    private SyllabusService syllabi;
    private SubjectGroupService groups;
    private HomeworkStatusService homework;
    private SubjectAllocationService allocations;
    private RolePortalReadController portal;
    private FileService files;
    private int number;

    // School: Class 8 with sections A and B, and last year's section. College: two departments with one semester each.
    private UUID schoolYear, lastYear, collegeYear, class8, sectionA, sectionB, oldSection;
    private UUID maths, science, mathsNow, mathsLastYear, scienceNow;
    private UUID physicsDept, artsDept, semPhysics, semArts, physicsSection, artsSection;
    private UUID optics, poetry, opticsOffering, poetryOffering;

    /** A signed-in person with one role. staffAssignment is null for a student or parent. */
    private record Actor(UUID user, TenantPrincipal principal, String role, UUID assignment, ScopeType scope, UUID staffAssignment) {}
    private record Student(UUID profile, UUID enrollment, Actor login, Actor parent, UUID institution) {}

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection(System.getenv("EDU360_T10_JDBC_URL"),
                System.getenv("EDU360_T10_JDBC_USER"), System.getenv("EDU360_T10_JDBC_PASSWORD"));
        connection.setAutoCommit(false);
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        PermissionEvaluatorService permissions = evaluator();
        AuditLogService audit = mock(AuditLogService.class);
        LearningAccess access = new LearningAccess(jdbc, permissions);
        TeacherSectionAccess teachers = new TeacherSectionAccess(jdbc);
        materials = new StudyMaterialService(jdbc, access, teachers, audit);
        syllabi = new SyllabusService(jdbc, access, teachers, audit);
        groups = new SubjectGroupService(jdbc, access, audit);
        homework = new HomeworkStatusService(jdbc, access, teachers, audit);
        allocations = new SubjectAllocationService(allocationRows(), permissions, audit);
        allocations.setSubjectGroups(groups);
        StudentProfileRepository students = mock(StudentProfileRepository.class);
        when(students.findByTenantIdAndUserAccountId(any(), any())).thenAnswer(c -> profile("user_account_id", c.getArgument(1)));
        GuardianChildReadGuard guard = mock(GuardianChildReadGuard.class);
        when(guard.requireActiveGuardianChild(any(), any(), any())).thenAnswer(c -> profile("student_profile_id", c.getArgument(2)).orElseThrow());
        portal = new RolePortalReadController(jdbc, permissions, students, guard);
        portal.setLearning(materials, syllabi);
        JdbcFileAccessPolicy policy = new JdbcFileAccessPolicy(jdbc);
        ReflectionTestUtils.setField(policy, "permissions", permissions);
        LocalFileStorage storage = mock(LocalFileStorage.class);
        when(storage.openRead(anyString())).thenAnswer(c -> new ByteArrayInputStream(new byte[] {1}));
        files = new FileService(fileRows(), storage, permissions, mock(FileContentInspector.class), mock(FileScanner.class), policy, audit, false);
        seed();
    }

    @AfterEach
    void undoEverything() throws Exception {
        TenantContext.clear();
        connection.rollback();
        connection.close();
    }

    // ---------------------------------------------------------------- study material

    @Test
    void aSchoolTeacherSharesMaterialAndEachRoleSeesItsOwnPart() {
        Actor teacher = teacher("SUBJECT_TEACHER", school), other = teacher("SUBJECT_TEACHER", school);
        Actor classTeacher = teacher("CLASS_TEACHER", school), principal = staff("SCHOOL_PRINCIPAL", school, null);
        teaches(teacher, mathsNow, sectionA, null);
        teaches(other, scienceNow, sectionB, null);
        jdbc.update("UPDATE app.section SET class_teacher_user_id=? WHERE section_id=?", classTeacher.user(), sectionA);
        Student inA = student(school, schoolYear, sectionA), inB = student(school, schoolYear, sectionB);
        UUID file = file(teacher, school, "STUDY_MATERIAL", "CLEAN");
        UUID otherFile = file(other, school, "STUDY_MATERIAL", "PENDING");
        asApplication();

        as(teacher);
        assertThat(materials.choices(tenant, teacher.principal(), school)).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("audience", "Class 8 - A").containsEntry("subjectName", "Maths"));
        Map<String, Object> made = material(teacher, school, mathsNow, sectionA, null, file);
        assertThat(made).containsEntry("audience", "Class 8 - A").containsEntry("fileReady", true).containsEntry("status", "ACTIVE");
        refused("SUBJECT_NOT_TAUGHT", () -> material(teacher, school, mathsNow, sectionB, null, file));
        refused("FILE_ALREADY_USED", () -> material(teacher, school, mathsNow, sectionA, null, file));
        refused("REFERENCE_NOT_FOUND", () -> material(teacher, school, mathsNow, sectionA, null, otherFile));
        assertThat(ids(materials.list(tenant, teacher.principal(), school))).containsExactly(made.get("id"));
        assertThat(materials.list(tenant, teacher.principal(), school)).containsEntry("canUpload", true).containsEntry("canOpen", true);

        as(other);
        Map<String, Object> second = material(other, school, scienceNow, sectionB, null, otherFile);
        assertThat(second).containsEntry("fileReady", false);
        assertThat(ids(materials.list(tenant, other.principal(), school))).containsExactly(second.get("id"));
        refused("STUDY_MATERIAL_OWNER_REQUIRED", () -> materials.archive(tenant, other.principal(), (UUID) made.get("id"), "1"));

        as(classTeacher);
        assertThat(ids(materials.list(tenant, classTeacher.principal(), school))).containsExactly(made.get("id"));
        as(principal);
        assertThat(ids(materials.list(tenant, principal.principal(), school))).containsExactlyInAnyOrder(made.get("id"), second.get("id"));
        assertThat(materials.list(tenant, principal.principal(), school)).containsEntry("canUpload", false).containsEntry("canOpen", true);

        assertThat(portalMaterials(inA)).containsExactly(made.get("id"));
        assertThat(portalMaterials(inB)).containsExactly(second.get("id"));

        as(teacher);
        refused("VERSION_CONFLICT", () -> materials.archive(tenant, teacher.principal(), (UUID) made.get("id"), "9"));
        refused("IF_MATCH_REQUIRED", () -> materials.archive(tenant, teacher.principal(), (UUID) made.get("id"), null));
        assertThat(materials.archive(tenant, teacher.principal(), (UUID) made.get("id"), "\"1\"")).containsEntry("status", "ARCHIVED");
        assertThat(materials.archive(tenant, teacher.principal(), (UUID) made.get("id"), "1")).containsEntry("status", "ARCHIVED");
        assertThat(ids(materials.list(tenant, teacher.principal(), school))).isEmpty();
        assertThat(portalMaterials(inA)).isEmpty();
    }

    @Test
    void groupMaterialReachesOnlyTheStudentsOfTheGroup() {
        Actor teacher = teacher("SUBJECT_TEACHER", school);
        UUID group = group(mathsNow, "Olympiad", school);
        teaches(teacher, mathsNow, null, group);
        Student member = student(school, schoolYear, sectionA), classmate = student(school, schoolYear, sectionA);
        member(group, member, school);
        UUID file = file(teacher, school, "STUDY_MATERIAL", "CLEAN");
        asApplication();
        as(teacher);
        assertThat(materials.choices(tenant, teacher.principal(), school)).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("audience", "Olympiad").containsEntry("subjectGroupId", group));
        UUID made = (UUID) material(teacher, school, mathsNow, null, group, file).get("id");
        assertThat(ids(materials.list(tenant, teacher.principal(), school))).containsExactly(made);
        assertThat(portalMaterials(member)).containsExactly(made);
        assertThat(portalMaterials(classmate)).isEmpty();
        assertThat(opens(member.login(), file)).isTrue();
        assertThat(opens(member.parent(), file)).isTrue();
        assertThat(opens(classmate.login(), file)).isFalse();
        jdbc.update("UPDATE app.subject_group SET status='ARCHIVED' WHERE subject_group_id=?", group);
        assertThat(portalMaterials(member)).isEmpty();
        assertThat(opens(member.login(), file)).isFalse();
        as(teacher);
        assertThat(materials.choices(tenant, teacher.principal(), school)).isEmpty();
    }

    @Test
    void aCollegeDepartmentRoleSeesItsDepartmentAndWhatItTeachesElsewhere() {
        Actor professor = teacher("PROFESSOR", college);
        Actor hod = staff("HEAD_OF_DEPARTMENT", college, physicsDept), otherHod = staff("HEAD_OF_DEPARTMENT", college, artsDept);
        Actor head = staff("PRINCIPAL_COLLEGE", college, null);
        teaches(professor, opticsOffering, physicsSection, null);
        teaches(otherHod, opticsOffering, physicsSection, null);
        Student student = student(college, collegeYear, physicsSection), arts = student(college, collegeYear, artsSection);
        UUID file = file(professor, college, "STUDY_MATERIAL", "CLEAN"), hodFile = file(otherHod, college, "STUDY_MATERIAL", "CLEAN");
        asApplication();
        as(professor);
        assertThat(materials.choices(tenant, professor.principal(), college)).singleElement()
                .extracting(row -> row.get("audience")).isEqualTo("Semester 1 - P");
        Object made = material(professor, college, opticsOffering, physicsSection, null, file).get("id");
        as(otherHod);
        Object own = material(otherHod, college, opticsOffering, physicsSection, null, hodFile).get("id");
        assertThat(ids(materials.list(tenant, otherHod.principal(), college))).as("own upload outside the department").containsExactly(own);
        assertThat(opens(otherHod, hodFile)).isTrue();
        assertThat(materials.list(tenant, otherHod.principal(), college)).containsEntry("canUpload", true).containsEntry("canOpen", true);
        as(hod);
        assertThat(ids(materials.list(tenant, hod.principal(), college))).containsExactlyInAnyOrder(made, own);
        as(head);
        assertThat(ids(materials.list(tenant, head.principal(), college))).containsExactlyInAnyOrder(made, own);
        assertThat(portalMaterials(student)).containsExactlyInAnyOrder(made, own);
        assertThat(portalMaterials(arts)).isEmpty();
        jdbc.update("UPDATE app.academic_session SET status='CLOSED' WHERE academic_session_id=?", collegeYear);
        as(professor);
        assertThat(materials.choices(tenant, professor.principal(), college)).isEmpty();
        refused("ACADEMIC_YEAR_CLOSED", () -> material(professor, college, opticsOffering, physicsSection, null, file));
    }

    @Test
    void studyMaterialFilesOpenForTheRightPeopleOnly() {
        Actor uploader = teacher("SUBJECT_TEACHER", school), colleague = teacher("SUBJECT_TEACHER", school), stranger = teacher("SUBJECT_TEACHER", school);
        Actor classTeacher = teacher("CLASS_TEACHER", school), otherClassTeacher = teacher("CLASS_TEACHER", school);
        Actor principal = staff("SCHOOL_PRINCIPAL", school, null), vice = staff("VICE_PRINCIPAL_SCHOOL", school, null);
        Actor accountant = staff("SCHOOL_ACCOUNTANT", school, null);
        teaches(uploader, mathsNow, sectionA, null);
        teaches(colleague, mathsNow, sectionA, null);
        teaches(stranger, scienceNow, sectionA, null);
        // One class teacher through the section, the other through a dated assignment to section B.
        jdbc.update("UPDATE app.section SET class_teacher_user_id=? WHERE section_id=?", classTeacher.user(), sectionA);
        jdbc.update("INSERT INTO app.class_teacher_assignment(tenant_id,class_teacher_assignment_id,institution_id,section_id,staff_assignment_id,effective_from,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)",
                tenant, UUID.randomUUID(), school, sectionB, otherClassTeacher.staffAssignment(), today.minusMonths(1), office, office);
        Student own = student(school, schoolYear, sectionA), other = student(school, schoolYear, sectionB);
        UUID file = file(uploader, school, "STUDY_MATERIAL", "CLEAN"), fileB = file(uploader, school, "STUDY_MATERIAL", "CLEAN");
        material(uploader, school, mathsNow, sectionA, file);
        material(uploader, school, mathsNow, sectionB, fileB);
        asApplication();
        for (Actor allowed : List.of(uploader, colleague, classTeacher, principal, vice, own.login(), own.parent())) {
            assertThat(opens(allowed, file)).as(allowed.role()).isTrue();
        }
        for (Actor denied : List.of(stranger, otherClassTeacher, accountant, other.login(), other.parent())) {
            assertThat(opens(denied, file)).as(denied.role()).isFalse();
        }
        assertThat(opens(otherClassTeacher, fileB)).as("class teacher by dated assignment").isTrue();
        assertThat(opens(classTeacher, fileB)).isFalse();
    }

    @Test
    void collegeFilesFollowTheDepartment() {
        Actor professor = teacher("PROFESSOR", college), stranger = teacher("ASSISTANT_PROFESSOR", college);
        Actor hod = staff("HEAD_OF_DEPARTMENT", college, physicsDept), otherHod = staff("HEAD_OF_DEPARTMENT", college, artsDept);
        Actor coordinator = staff("DEPARTMENT_COORDINATOR", college, physicsDept), head = staff("PRINCIPAL_COLLEGE", college, null);
        teaches(professor, opticsOffering, physicsSection, null);
        teaches(stranger, poetryOffering, artsSection, null);
        Student own = student(college, collegeYear, physicsSection), other = student(college, collegeYear, artsSection);
        UUID file = file(professor, college, "STUDY_MATERIAL", "CLEAN");
        material(professor, college, opticsOffering, physicsSection, file);
        UUID published = file(hod, college, "SYLLABUS", "CLEAN"), draft = file(hod, college, "SYLLABUS", "CLEAN");
        syllabus(college, optics, null, 1, published, "PUBLISHED");
        syllabus(college, optics, null, 2, draft, "DRAFT");
        asApplication();
        for (Actor allowed : List.of(professor, hod, head, own.login(), own.parent())) {
            assertThat(opens(allowed, file)).as("material " + allowed.role()).isTrue();
        }
        for (Actor denied : List.of(stranger, otherHod, other.login(), other.parent())) {
            assertThat(opens(denied, file)).as("material " + denied.role()).isFalse();
        }
        for (Actor allowed : List.of(professor, hod, coordinator, head, own.login(), own.parent())) {
            assertThat(opens(allowed, published)).as("syllabus " + allowed.role()).isTrue();
        }
        for (Actor denied : List.of(stranger, otherHod, other.login(), other.parent())) {
            assertThat(opens(denied, published)).as("syllabus " + denied.role()).isFalse();
        }
        assertThat(opens(hod, draft)).isTrue();
        assertThat(opens(coordinator, draft)).isTrue();
        for (Actor denied : List.of(professor, head, otherHod, own.login(), own.parent())) {
            assertThat(opens(denied, draft)).as("draft " + denied.role()).isFalse();
        }
    }

    // ---------------------------------------------------------------- syllabus

    @Test
    void aSchoolSyllabusGoesFromDraftToPublishedToSuperseded() {
        Actor vice = staff("VICE_PRINCIPAL_SCHOOL", school, null), principal = staff("SCHOOL_PRINCIPAL", school, null);
        Actor teacher = teacher("SUBJECT_TEACHER", school), stranger = teacher("SUBJECT_TEACHER", school);
        teaches(teacher, mathsNow, sectionA, null);
        teaches(stranger, scienceNow, sectionA, null);
        Student student = student(school, schoolYear, sectionA);
        UUID pending = file(vice, school, "SYLLABUS", "PENDING");
        asApplication();
        as(vice);
        UUID first = (UUID) create(vice, school, maths, null, "Numbers").get("id");
        refused("SYLLABUS_DRAFT_EXISTS", () -> create(vice, school, maths, null, "Again"));
        refused("REFERENCE_NOT_FOUND", () -> create(vice, school, science, lastYear, "Not taught last year"));
        refused("VALIDATION_FAILED", () -> create(vice, school, science, null, "  "));
        assertThatThrownBy(() -> create(vice, school, optics, null, "Other institution")).isInstanceOf(ResourceNotFoundException.class);
        assertThat(edit(vice, first, "Numbers and shapes", "1")).containsEntry("contentText", "Numbers and shapes").containsEntry("version", 2);
        refused("VERSION_CONFLICT", () -> edit(vice, first, "Stale", "1"));
        refused("VERSION_CONFLICT", () -> publishStale(vice, first));
        assertThat(portalSyllabus(student)).isEmpty();
        as(vice);
        assertThat(syllabi.publish(tenant, vice.principal(), first, "2")).containsEntry("status", "PUBLISHED").containsEntry("versionNo", 1);
        refused("INVALID_STATUS_CHANGE", () -> edit(vice, first, "Too late", "3"));
        assertThat(portalSyllabus(student)).containsExactly("Numbers and shapes");

        as(vice);
        Map<String, Object> second = create(vice, school, maths, null, "Second version");
        assertThat(second).containsEntry("versionNo", 2);
        assertThat(syllabi.update(tenant, vice.principal(), (UUID) second.get("id"), new SyllabusService.UpdateRequest("Second version", pending), "1"))
                .containsEntry("fileReady", false);
        refused("FILE_NOT_AVAILABLE", () -> syllabi.publish(tenant, vice.principal(), (UUID) second.get("id"), "2"));
        jdbc.update("UPDATE app.file_object SET scan_status='CLEAN' WHERE file_id=?", pending);
        syllabi.publish(tenant, vice.principal(), (UUID) second.get("id"), "2");
        assertThat(jdbc.queryForObject("SELECT status FROM app.syllabus WHERE syllabus_id=?", String.class, first)).isEqualTo("SUPERSEDED");
        assertThat(portalSyllabus(student)).containsExactly("Second version");

        // The version of this year replaces the general one for the student; the general one stays published.
        as(vice);
        Map<String, Object> year = create(vice, school, maths, schoolYear, "This year");
        assertThat(year).containsEntry("versionNo", 1).containsEntry("academicSessionName", "Year now");
        syllabi.publish(tenant, vice.principal(), (UUID) year.get("id"), "1");
        assertThat(portalSyllabus(student)).containsExactly("This year");

        as(vice);
        assertThat(ids(syllabi.list(tenant, vice.principal(), school))).hasSize(3);
        assertThat(syllabi.list(tenant, vice.principal(), school)).containsEntry("canManage", true).containsEntry("canOpen", true)
                .extracting("subjects").asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST).hasSize(2);
        as(principal);
        assertThat(ids(syllabi.list(tenant, principal.principal(), school))).as("published only").hasSize(2);
        assertThat(syllabi.list(tenant, principal.principal(), school)).containsEntry("canManage", false);
        denied(() -> create(principal, school, science, null, "Not allowed"));
        as(teacher);
        assertThat(ids(syllabi.list(tenant, teacher.principal(), school))).hasSize(2);
        as(stranger);
        assertThat(ids(syllabi.list(tenant, stranger.principal(), school))).isEmpty();
    }

    @Test
    void aClassTeacherReadsTheSyllabusOfTheOwnClassOnly() {
        Actor bySection = teacher("CLASS_TEACHER", school), byDate = teacher("CLASS_TEACHER", school), lastYears = teacher("CLASS_TEACHER", school);
        Actor subjectTeacher = teacher("SUBJECT_TEACHER", school), uploader = staff("VICE_PRINCIPAL_SCHOOL", school, null);
        teaches(subjectTeacher, mathsNow, sectionA, null);
        jdbc.update("UPDATE app.section SET class_teacher_user_id=? WHERE section_id=?", bySection.user(), sectionA);
        jdbc.update("UPDATE app.section SET class_teacher_user_id=? WHERE section_id=?", lastYears.user(), oldSection);
        jdbc.update("INSERT INTO app.class_teacher_assignment(tenant_id,class_teacher_assignment_id,institution_id,section_id,staff_assignment_id,effective_from,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?)",
                tenant, UUID.randomUUID(), school, sectionB, byDate.staffAssignment(), today.minusMonths(1), office, office);
        UUID file = file(uploader, school, "SYLLABUS", "CLEAN"), draft = file(uploader, school, "SYLLABUS", "CLEAN");
        syllabus(school, science, null, 1, file, "PUBLISHED");
        syllabus(school, science, null, 2, draft, "DRAFT");
        asApplication();
        for (Actor allowed : List.of(bySection, byDate)) {
            assertThat(opens(allowed, file)).isTrue();
            assertThat(opens(allowed, draft)).isFalse();
            assertThat(ids(syllabi.list(tenant, allowed.principal(), school))).hasSize(1);
        }
        // Science is not taught in last year's class, and a subject teacher reads assigned subjects only.
        for (Actor denied : List.of(lastYears, subjectTeacher)) {
            assertThat(opens(denied, file)).isFalse();
            assertThat(ids(syllabi.list(tenant, denied.principal(), school))).isEmpty();
        }
    }

    @Test
    void aCollegeSyllabusBelongsToTheDepartment() {
        Actor hod = staff("HEAD_OF_DEPARTMENT", college, physicsDept), otherHod = staff("HEAD_OF_DEPARTMENT", college, artsDept);
        Actor coordinator = staff("DEPARTMENT_COORDINATOR", college, physicsDept);
        Student student = student(college, collegeYear, physicsSection), arts = student(college, collegeYear, artsSection);
        asApplication();
        as(otherHod);
        denied(() -> create(otherHod, college, optics, null, "Wrong department"));
        as(hod);
        UUID id = (UUID) create(hod, college, optics, collegeYear, "Light").get("id");
        assertThat(syllabi.list(tenant, hod.principal(), college)).containsEntry("canManage", true)
                .extracting("subjects").asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST).hasSize(1);
        as(otherHod);
        assertThat(ids(syllabi.list(tenant, otherHod.principal(), college))).isEmpty();
        denied(() -> syllabi.publish(tenant, otherHod.principal(), id, "1"));
        as(coordinator);
        syllabi.publish(tenant, coordinator.principal(), id, "1");
        assertThat(portalSyllabus(student)).containsExactly("Light");
        assertThat(portalSyllabus(arts)).isEmpty();
    }

    @Test
    void theOwnerOfAStandaloneSchoolRunsSyllabusAndGroupsForTheWholeTenant() {
        jdbc.update("UPDATE app.tenant_local SET tenant_type='STANDALONE_SCHOOL' WHERE tenant_id=?", tenant);
        Actor admin = person("SCHOOL_ADMIN", UserType.STAFF, ScopeType.TENANT, null, null);
        Actor management = person("MANAGEMENT", UserType.GOVERNANCE, ScopeType.TENANT, null, null);
        UUID file = file(admin, school, "SYLLABUS", "CLEAN");
        asApplication();
        as(admin);
        UUID id = (UUID) syllabi.create(tenant, admin.principal(), new SyllabusService.CreateRequest(school, maths, null, null, file)).get("id");
        assertThat(opens(admin, file)).isTrue();
        assertThat(opens(management, file)).as("a draft").isFalse();
        as(admin);
        syllabi.publish(tenant, admin.principal(), id, "1");
        assertThat(opens(management, file)).isTrue();
        as(admin);
        assertThat(syllabi.list(tenant, admin.principal(), school)).containsEntry("canManage", true);
        groups.create(tenant, admin.principal(), new SubjectGroupService.CreateRequest(school, mathsNow, "Olympiad"));
        assertThat(groups.list(tenant, admin.principal(), school)).hasSize(1);
        denied(() -> materials.list(tenant, admin.principal(), school));
        as(management);
        assertThat(ids(syllabi.list(tenant, management.principal(), school))).hasSize(1);
        assertThat(syllabi.list(tenant, management.principal(), school)).containsEntry("canManage", false).containsEntry("canOpen", true);
        assertThat(groups.list(tenant, management.principal(), school)).hasSize(1);
        assertThat(materials.list(tenant, management.principal(), school)).containsEntry("canUpload", false).containsEntry("canOpen", false);
        denied(() -> groups.create(tenant, management.principal(), new SubjectGroupService.CreateRequest(school, mathsNow, "Second")));
    }

    // ---------------------------------------------------------------- subject groups

    @Test
    void aGroupIsMadeRenamedFilledAndArchived() {
        Actor principal = staff("SCHOOL_PRINCIPAL", school, null), teacher = teacher("SUBJECT_TEACHER", school);
        Student one = student(school, schoolYear, sectionA), two = student(school, schoolYear, sectionB), old = student(school, lastYear, oldSection);
        asApplication();
        as(principal);
        Map<String, Object> made = groups.create(tenant, principal.principal(), new SubjectGroupService.CreateRequest(school, mathsNow, " Olympiad "));
        UUID id = (UUID) made.get("id");
        assertThat(made).containsEntry("groupName", "Olympiad").containsEntry("className", "Class 8").containsEntry("memberCount", 0L);
        assertThatThrownBy(() -> groups.create(tenant, principal.principal(), new SubjectGroupService.CreateRequest(school, mathsNow, "olympiad")))
                .isInstanceOf(DuplicateResourceException.class);
        assertThat(update(principal, id, "Maths club", null, "1")).containsEntry("groupName", "Maths club").containsEntry("version", 2);
        refused("VERSION_CONFLICT", () -> update(principal, id, "Stale", null, "1"));

        assertThat(rows(groups.members(tenant, principal.principal(), id), "candidates")).extracting(row -> row.get("enrollmentId"))
                .containsExactlyInAnyOrder(one.enrollment(), two.enrollment());
        refused("STUDENT_NOT_ELIGIBLE", () -> add(principal, id, one, old));
        assertThat(rows(groups.members(tenant, principal.principal(), id), "members")).as("all or nothing").isEmpty();
        Map<String, Object> filled = add(principal, id, one, two);
        assertThat(rows(filled, "members")).hasSize(2);
        assertThat(rows(filled, "candidates")).isEmpty();
        assertThat(rows(add(principal, id, one), "members")).as("adding twice changes nothing").hasSize(2);
        assertThat(groups.list(tenant, principal.principal(), school)).singleElement().satisfies(row -> assertThat(row).containsEntry("memberCount", 2L));

        // The database refuses a student of another year too, whatever the service does.
        assertThatThrownBy(() -> inSavepoint(() -> member(id, old, school))).hasMessageContaining("SUBJECT_GROUP_SESSION_MISMATCH");

        UUID first = memberId(id, one), second = memberId(id, two);
        assertThat(rows(groups.removeMember(tenant, principal.principal(), id, first), "members")).hasSize(1);
        assertThatThrownBy(() -> groups.removeMember(tenant, principal.principal(), id, first)).isInstanceOf(ResourceNotFoundException.class);
        asOwner();
        attendance(id, two);
        asApplication();
        refused("SUBJECT_IN_USE", () -> groups.removeMember(tenant, principal.principal(), id, second));

        assertThat(update(principal, id, null, "ARCHIVED", "2")).containsEntry("status", "ARCHIVED");
        refused("INVALID_STATUS_CHANGE", () -> add(principal, id, one));
        as(teacher);
        denied(() -> groups.list(tenant, teacher.principal(), school));
        denied(() -> groups.members(tenant, teacher.principal(), id));
    }

    @Test
    void aGroupInThePublishedTimetableIsNotArchived() {
        Actor principal = staff("SCHOOL_PRINCIPAL", school, null), teacher = teacher("SUBJECT_TEACHER", school);
        UUID id = group(mathsNow, "Olympiad", school);
        UUID allocation = teaches(teacher, mathsNow, null, id);
        jdbc.update("""
            INSERT INTO app.timetable_slot(tenant_id,timetable_slot_id,institution_id,academic_session_id,subject_group_id,subject_allocation_id,
                day_of_week,period_no,start_time,end_time,status,valid_from,created_by,updated_by)
            VALUES (?,?,?,?,?,?,1,1,'09:00','09:45','PUBLISHED',?,?,?)
            """, tenant, UUID.randomUUID(), school, schoolYear, id, allocation, today.minusMonths(1), office, office);
        asApplication();
        as(principal);
        refused("SUBJECT_IN_USE", () -> update(principal, id, null, "ARCHIVED", "1"));
        jdbc.update("UPDATE app.timetable_slot SET valid_to=? WHERE subject_group_id=?", today.minusDays(2), id);
        assertThat(update(principal, id, null, "ARCHIVED", "1")).containsEntry("status", "ARCHIVED");
    }

    @Test
    void collegeGroupsFollowTheSemesterAndTheDepartment() {
        Actor head = staff("PRINCIPAL_COLLEGE", college, null), hod = staff("HEAD_OF_DEPARTMENT", college, physicsDept);
        Actor otherHod = staff("HEAD_OF_DEPARTMENT", college, artsDept);
        Student one = student(college, collegeYear, physicsSection), arts = student(college, collegeYear, artsSection);
        asApplication();
        as(head);
        Map<String, Object> made = groups.create(tenant, head.principal(), new SubjectGroupService.CreateRequest(college, opticsOffering, "Lab batch"));
        UUID id = (UUID) made.get("id");
        assertThat(made).containsEntry("className", "BSc Physics - Semester 1");
        refused("STUDENT_NOT_ELIGIBLE", () -> add(head, id, arts));
        assertThat(rows(add(head, id, one), "members")).hasSize(1);
        as(hod);
        assertThat(groups.list(tenant, hod.principal(), college)).hasSize(1);
        denied(() -> groups.create(tenant, hod.principal(), new SubjectGroupService.CreateRequest(college, opticsOffering, "Mine")));
        as(otherHod);
        assertThat(groups.list(tenant, otherHod.principal(), college)).isEmpty();
    }

    @Test
    void aTeacherIsGivenToAnActiveGroupOfTheSameSubjectOnce() {
        Actor admin = person("SCHOOL_ADMIN", UserType.STAFF, ScopeType.INSTITUTION, school, null), teacher = teacher("SUBJECT_TEACHER", school);
        UUID id = group(mathsNow, "Olympiad", school), archived = group(mathsNow, "Old", school);
        jdbc.update("UPDATE app.subject_group SET status='ARCHIVED' WHERE subject_group_id=?", archived);
        asApplication();
        as(admin);
        refused("REFERENCE_NOT_FOUND", () -> allocate(admin, scienceNow, id, teacher));
        refused("REFERENCE_NOT_FOUND", () -> allocate(admin, mathsNow, archived, teacher));
        // The staff check needs a JPA repository, so the row itself is written by the test; the group rule above and below is real.
        teaches(teacher, mathsNow, null, id);
        refused("SUBJECT_TEACHER_ALREADY_ASSIGNED", () -> allocate(admin, mathsNow, id, teacher));
        assertThat(groups.list(tenant, admin.principal(), school)).filteredOn(row -> id.equals(row.get("id"))).singleElement()
                .satisfies(row -> assertThat(row.get("teachers")).isEqualTo("SUBJECT_TEACHER"));
    }

    // ---------------------------------------------------------------- homework

    @Test
    void theTeacherMarksHomeworkAndTheFamilySeesIt() {
        Actor teacher = teacher("SUBJECT_TEACHER", school), colleague = teacher("SUBJECT_TEACHER", school), stranger = teacher("SUBJECT_TEACHER", school);
        Actor classTeacher = teacher("CLASS_TEACHER", school), principal = staff("SCHOOL_PRINCIPAL", school, null);
        teaches(teacher, mathsNow, sectionA, null);
        teaches(colleague, mathsNow, sectionA, null);
        teaches(stranger, scienceNow, sectionA, null);
        jdbc.update("UPDATE app.section SET class_teacher_user_id=? WHERE section_id=?", classTeacher.user(), sectionA);
        jdbc.update("UPDATE app.school_class SET student_login_enabled=true WHERE class_id=?", class8);
        Student one = student(school, schoolYear, sectionA), two = student(school, schoolYear, sectionA), other = student(school, schoolYear, sectionB);
        UUID work = assignment(teacher, school, mathsNow, sectionA, "PUBLISHED", 2), draft = assignment(teacher, school, mathsNow, sectionA, "DRAFT", 2);
        UUID old = assignment(teacher, school, mathsNow, sectionA, "CLOSED", -40);
        asApplication();
        assertThat(portalHomework(one)).singleElement().satisfies(row -> assertThat(row).containsEntry("assignment_id", work)
                .containsEntry("online_submission", false).containsEntry("homework_status", null).containsEntry("submission_status", null));

        as(teacher);
        assertThat(rows(homework.list(tenant, teacher.principal(), work), "items")).hasSize(2).allSatisfy(row -> assertThat(row.get("status")).isNull());
        assertThat(rows(mark(teacher, work, one, "PENDING", " Finish question 3 "), "items")).filteredOn(row -> one.enrollment().equals(row.get("enrollmentId")))
                .singleElement().satisfies(row -> assertThat(row).containsEntry("status", "PENDING").containsEntry("teacherRemark", "Finish question 3"));
        mark(teacher, work, one, "PENDING", "Finish question 3");
        assertThat(jdbc.queryForObject("SELECT row_version FROM app.homework_status WHERE enrollment_id=?", Integer.class, one.enrollment()))
                .as("the same mark again changes nothing").isEqualTo(1);
        as(colleague);
        mark(colleague, work, one, "COMPLETED", null);
        assertThat(jdbc.queryForMap("SELECT status,teacher_remark,marked_by,row_version FROM app.homework_status WHERE enrollment_id=?", one.enrollment()))
                .containsEntry("status", "COMPLETED").containsEntry("teacher_remark", null).containsEntry("marked_by", colleague.user()).containsEntry("row_version", 2);
        as(classTeacher);
        mark(classTeacher, work, two, "NOT_SUBMITTED", null);

        as(teacher);
        refused("ASSIGNMENT_STATUS_INVALID", () -> mark(teacher, draft, one, "COMPLETED", null));
        refused("REFERENCE_NOT_FOUND", () -> mark(teacher, work, other, "COMPLETED", null));
        as(stranger);
        assertThatThrownBy(() -> mark(stranger, work, one, "PENDING", null)).isInstanceOf(ResourceNotFoundException.class);
        as(principal);
        denied(() -> homework.list(tenant, principal.principal(), work));

        assertThat(portalHomework(one)).singleElement().satisfies(row -> assertThat(row).containsEntry("homework_status", "COMPLETED"));
        assertThat(portalHomework(two)).singleElement().satisfies(row -> assertThat(row).containsEntry("homework_status", "NOT_SUBMITTED"));
        assertThat(portalHomework(other)).isEmpty();
        as(teacher);
        mark(teacher, old, one, "COMPLETED", "Late but good");
        assertThat(portalHomework(one)).as("work marked today stays readable even when it was due long ago").hasSize(2);
    }

    @Test
    void collegeWorkShowsTheOwnSubmissionBeforeAndAfterGrading() {
        Actor professor = teacher("PROFESSOR", college), marker = teacher("SUBJECT_TEACHER", college);
        teaches(professor, opticsOffering, physicsSection, null);
        teaches(marker, opticsOffering, physicsSection, null);
        Student one = student(college, collegeYear, physicsSection), two = student(college, collegeYear, physicsSection);
        UUID work = assignment(professor, college, opticsOffering, physicsSection, "PUBLISHED", 3), old = assignment(professor, college, opticsOffering, physicsSection, "CLOSED", -40);
        submission(work, one, "SUBMITTED");
        submission(old, one, "SUBMITTED");
        asApplication();
        as(professor);
        denied(() -> mark(professor, work, one, "COMPLETED", null));
        as(marker);
        refused("HOMEWORK_SCHOOL_ONLY", () -> mark(marker, work, one, "COMPLETED", null));

        assertThat(portalHomework(one)).singleElement().satisfies(row -> assertThat(row).containsEntry("assignment_id", work)
                .containsEntry("online_submission", true).containsEntry("submission_status", "SUBMITTED").containsEntry("final_marks", null));
        assertThat(portalHomework(two)).singleElement().satisfies(row -> assertThat(row).containsEntry("submission_status", null));
        jdbc.update("UPDATE app.assignment_submission SET status='GRADED',marks_awarded=8,final_marks=8,feedback='Good',graded_by_user_id=?,graded_at=now()", professor.user());
        assertThat(portalHomework(one)).hasSize(2).allSatisfy(row -> {
            assertThat(row).containsEntry("submission_status", "GRADED").containsEntry("feedback", "Good");
            assertThat((BigDecimal) row.get("final_marks")).isEqualByComparingTo("8");
        });
        assertThat(portalHomework(two)).hasSize(1);
    }

    // ---------------------------------------------------------------- calls

    private Map<String, Object> material(Actor by, UUID institution, UUID offering, UUID section, UUID group, UUID file) {
        return materials.create(tenant, by.principal(), new StudyMaterialService.CreateRequest(institution, offering, section, group, "Notes", null, file));
    }

    private Map<String, Object> create(Actor by, UUID institution, UUID subject, UUID year, String text) {
        return syllabi.create(tenant, by.principal(), new SyllabusService.CreateRequest(institution, subject, year, text, null));
    }

    private Map<String, Object> edit(Actor by, UUID id, String text, String version) {
        return syllabi.update(tenant, by.principal(), id, new SyllabusService.UpdateRequest(text, null), version);
    }

    private void publishStale(Actor by, UUID id) { syllabi.publish(tenant, by.principal(), id, "1"); }

    private Map<String, Object> update(Actor by, UUID id, String name, String status, String version) {
        return groups.update(tenant, by.principal(), id, new SubjectGroupService.UpdateRequest(name, status), version);
    }

    private Map<String, Object> add(Actor by, UUID id, Student... students) {
        return groups.addMembers(tenant, by.principal(), id, new SubjectGroupService.MembersRequest(Stream.of(students).map(Student::enrollment).toList()));
    }

    private void allocate(Actor by, UUID offering, UUID group, Actor teacher) {
        allocations.allocateSubject(tenant, by.principal(), new CreateSubjectAllocationRequest(school, offering, null, group, teacher.staffAssignment()));
    }

    private Map<String, Object> mark(Actor by, UUID work, Student student, String status, String remark) {
        return homework.mark(tenant, by.principal(), work, new HomeworkStatusService.Batch(List.of(new HomeworkStatusService.Item(student.enrollment(), status, remark))));
    }

    /** What the student and the parent see; both must be the same list. */
    private List<Object> portalMaterials(Student s) {
        as(s.login());
        List<Object> own = column(portal.studentStudyMaterials(tenant, auth(s.login())), "id");
        as(s.parent());
        assertThat(column(portal.guardianStudyMaterials(tenant, s.profile(), auth(s.parent())), "id")).isEqualTo(own);
        return own;
    }

    private List<Object> portalSyllabus(Student s) {
        as(s.login());
        List<Object> own = column(portal.studentSyllabus(tenant, auth(s.login())), "contentText");
        as(s.parent());
        assertThat(column(portal.guardianSyllabus(tenant, s.profile(), auth(s.parent())), "contentText")).isEqualTo(own);
        return own;
    }

    private List<Map<String, Object>> portalHomework(Student s) {
        as(s.login());
        List<Map<String, Object>> own = portal.studentHomeworkList(tenant, auth(s.login())).getBody();
        as(s.parent());
        assertThat(portal.guardianHomework(tenant, s.profile(), auth(s.parent())).getBody()).isEqualTo(own);
        return own;
    }

    /** The full download path: the access rule and then the permission check of the role. */
    private boolean opens(Actor who, UUID file) {
        as(who);
        try {
            files.download(who.principal(), file);
            return true;
        } catch (UnauthorizedException refused) {
            return false;
        }
    }

    private void refused(String code, Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessRuleViolationException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(code));
    }

    private void denied(Runnable call) { assertThatThrownBy(call::run).isInstanceOf(UnauthorizedException.class); }

    private void inSavepoint(Runnable call) {
        jdbc.execute("SAVEPOINT refused");
        try { call.run(); } finally { jdbc.execute("ROLLBACK TO SAVEPOINT refused"); }
    }

    private static Authentication auth(Actor who) { return new UsernamePasswordAuthenticationToken(who.principal(), null, List.of()); }

    private static List<Object> column(List<Map<String, Object>> rows, String name) { return rows.stream().map(row -> row.get(name)).toList(); }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Map<String, Object> answer, String name) { return (List<Map<String, Object>>) answer.get(name); }

    private static List<Object> ids(Map<String, Object> answer) { return column(rows(answer, "items"), "id"); }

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
        return new Student(profile, enrollment, login, parent, institution);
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

    private UUID memberId(UUID group, Student student) {
        return jdbc.queryForObject("SELECT subject_group_member_id FROM app.subject_group_member WHERE subject_group_id=? AND enrollment_id=?", UUID.class, group, student.enrollment());
    }

    /** Attendance needs a published timetable period; only the row matters here, so the checks of other features are skipped. */
    private void attendance(UUID group, Student student) {
        UUID session = UUID.randomUUID();
        jdbc.execute("SET LOCAL session_replication_role = replica");
        jdbc.update("INSERT INTO app.attendance_session(tenant_id,attendance_session_id,institution_id,subject_group_id,session_kind,attendance_date,academic_year,marked_by_user_id,marked_as,created_by,updated_by) VALUES (?,?,?,?,'PERIOD',?,?,?,'ASSIGNED',?,?)",
                tenant, session, school, group, today, today.getYear(), office, office, office);
        jdbc.update("INSERT INTO app.attendance_entry(tenant_id,attendance_entry_id,institution_id,attendance_session_id,enrollment_id,academic_year,status,recorded_by_user_id,created_by,updated_by) VALUES (?,?,?,?,?,?,'PRESENT',?,?,?)",
                tenant, UUID.randomUUID(), school, session, student.enrollment(), today.getYear(), office, office, office);
        jdbc.execute("SET LOCAL session_replication_role = origin");
    }

    private UUID file(Actor by, UUID institution, String purpose, String scan) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.file_object(tenant_id,file_id,institution_id,purpose,storage_key,original_filename,content_type,size_bytes,sha256,scan_status,status,uploaded_by,created_by,updated_by) VALUES (?,?,?,?,'key','notes.pdf','application/pdf',10,?,?,'ACTIVE',?,?,?)",
                tenant, id, institution, purpose, "a".repeat(64), scan, by.user(), office, office);
        return id;
    }

    /** Written directly, for the tests that are only about who may open the file. */
    private void material(Actor by, UUID institution, UUID offering, UUID section, UUID file) {
        jdbc.update("INSERT INTO app.study_material(tenant_id,study_material_id,institution_id,course_offering_id,section_id,title,file_id,uploaded_by,created_by,updated_by) VALUES (?,?,?,?,?,'Notes',?,?,?,?)",
                tenant, UUID.randomUUID(), institution, offering, section, file, by.user(), office, office);
    }

    private void syllabus(UUID institution, UUID subject, UUID year, int version, UUID file, String status) {
        jdbc.update("INSERT INTO app.syllabus(tenant_id,syllabus_id,institution_id,subject_id,academic_session_id,version_no,file_id,status,created_by,updated_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                tenant, UUID.randomUUID(), institution, subject, year, version, file, status, office, office);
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

    private SubjectAllocationRepository allocationRows() {
        SubjectAllocationRepository rows = mock(SubjectAllocationRepository.class);
        when(rows.findByIdTenantIdAndInstitutionId(any(), any())).thenAnswer(c -> new ArrayList<>(jdbc.query(
                "SELECT subject_allocation_id,course_offering_id,subject_group_id,staff_assignment_id,status FROM app.subject_allocation WHERE tenant_id=? AND institution_id=?",
                (rs, n) -> SubjectAllocation.builder().id(new SubjectAllocationId(tenant, rs.getObject(1, UUID.class))).courseOfferingId(rs.getObject(2, UUID.class))
                        .subjectGroupId(rs.getObject(3, UUID.class)).staffAssignmentId(rs.getObject(4, UUID.class)).status(rs.getString(5)).build(),
                (Object) c.getArgument(0), c.getArgument(1))));
        return rows;
    }

    private FileObjectRepository fileRows() {
        FileObjectRepository rows = mock(FileObjectRepository.class);
        when(rows.findById(any())).thenAnswer(c -> {
            FileObjectId id = c.getArgument(0);
            return jdbc.query("SELECT institution_id,purpose,scan_status,status,uploaded_by FROM app.file_object WHERE tenant_id=? AND file_id=?",
                    (rs, n) -> FileObject.builder().id(id).institutionId(rs.getObject(1, UUID.class)).purpose(rs.getString(2)).storageKey("key")
                            .originalFilename("notes.pdf").contentType("application/pdf").scanStatus(rs.getString(3)).status(rs.getString(4))
                            .uploadedBy(rs.getObject(5, UUID.class)).build(), id.getTenantId(), id.getFileId()).stream().findFirst();
        });
        return rows;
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
