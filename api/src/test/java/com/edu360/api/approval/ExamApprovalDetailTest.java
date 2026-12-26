package com.edu360.api.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edu360.api.approval.dto.DecideApprovalRequestDto;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.TenantContext;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** EX-17 and EX-28: the approver sees the marks, and an assigned class teacher may review only their own section's. */
class ExamApprovalDetailTest {
    private final ApprovalTestWorld t = new ApprovalTestWorld();
    private final UUID submission = UUID.randomUUID(), section = UUID.randomUUID();
    private JdbcTemplate jdbc;
    private UUID school, sender, classTeacher;
    private ApprovalRequest request;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource db = new DriverManagerDataSource(
                "jdbc:h2:mem:marks" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(db);
        for (String sql : new String[] {"CREATE SCHEMA app",
                "CREATE TABLE app.exam_paper_submission(tenant_id uuid,exam_paper_submission_id uuid,institution_id uuid,exam_schedule_id uuid,section_id uuid,submitted_by_user_id uuid)",
                "CREATE TABLE app.exam_schedule(tenant_id uuid,exam_schedule_id uuid,exam_cycle_id uuid,course_offering_id uuid,exam_date date,max_marks numeric(8,2),pass_marks numeric(8,2))",
                "CREATE TABLE app.exam_cycle(tenant_id uuid,exam_cycle_id uuid,cycle_name text)",
                "CREATE TABLE app.course_offering(tenant_id uuid,course_offering_id uuid,academic_session_id uuid,subject_id uuid)",
                "CREATE TABLE app.subject(tenant_id uuid,subject_id uuid,subject_name text)",
                "CREATE TABLE app.section(tenant_id uuid,section_id uuid,class_id uuid,section_name text)",
                "CREATE TABLE app.school_class(tenant_id uuid,class_id uuid,class_name text)",
                "CREATE TABLE app.student_enrollment(tenant_id uuid,institution_id uuid,section_id uuid,academic_session_id uuid,student_profile_id uuid)",
                "CREATE TABLE app.student_profile(tenant_id uuid,institution_id uuid,student_profile_id uuid,full_name text,student_code text)",
                "CREATE TABLE app.exam_mark(tenant_id uuid,exam_schedule_id uuid,student_profile_id uuid,marks_obtained numeric(8,2),is_absent boolean)",
                "CREATE TABLE app.user_account(tenant_id uuid,user_account_id uuid,display_name text)",
                "CREATE TABLE app.staff_profile(tenant_id uuid,staff_profile_id uuid,user_account_id uuid,full_name text,employment_status text)",
                "CREATE TABLE app.staff_assignment(tenant_id uuid,staff_assignment_id uuid,staff_profile_id uuid,status text)",
                "CREATE TABLE app.class_teacher_assignment(tenant_id uuid,section_id uuid,staff_assignment_id uuid,effective_to date)"}) {
            jdbc.execute(sql);
        }
        t.inbox.setDataSource(db);
        school = t.institution("SCHOOL", "ACTIVE");
        sender = t.staff("Sender", "SUBJECT_TEACHER", ScopeType.INSTITUTION, school);
        classTeacher = t.staff("Class teacher", "SUBJECT_TEACHER", ScopeType.INSTITUTION, school);
        request = t.request(ApprovalInboxService.SCHOOL_MARKS_PROCESS, "EXAM_PAPER_SUBMISSION", submission, school, sender,
                "CLASS_TEACHER", "SCHOOL_PRINCIPAL");
        t.steps.get(0).setApproverUserId(classTeacher);

        UUID paper = UUID.randomUUID(), cycle = UUID.randomUUID(), offering = UUID.randomUUID(), session = UUID.randomUUID(),
                subject = UUID.randomUUID(), grade = UUID.randomUUID();
        jdbc.update("INSERT INTO app.exam_paper_submission VALUES(?,?,?,?,?,?)", t.tenantId, submission, school, paper, section, sender);
        jdbc.update("INSERT INTO app.exam_schedule VALUES(?,?,?,?,DATE '2026-12-20',50,20)", t.tenantId, paper, cycle, offering);
        jdbc.update("INSERT INTO app.exam_cycle VALUES(?,?,'Mid-term')", t.tenantId, cycle);
        jdbc.update("INSERT INTO app.course_offering VALUES(?,?,?,?)", t.tenantId, offering, session, subject);
        jdbc.update("INSERT INTO app.subject VALUES(?,?,'English')", t.tenantId, subject);
        jdbc.update("INSERT INTO app.section VALUES(?,?,?,'A')", t.tenantId, section, grade);
        jdbc.update("INSERT INTO app.school_class VALUES(?,?,'LKG')", t.tenantId, grade);
        jdbc.update("INSERT INTO app.user_account VALUES(?,?,'Sender Name')", t.tenantId, sender);
        for (Object[] s : new Object[][] {{"Asha", "S-1", 44, false}, {"Ravi", "S-2", null, true}}) {
            UUID student = UUID.randomUUID();
            jdbc.update("INSERT INTO app.student_enrollment VALUES(?,?,?,?,?)", t.tenantId, school, section, session, student);
            jdbc.update("INSERT INTO app.student_profile VALUES(?,?,?,?,?)", t.tenantId, school, student, s[0], s[1]);
            jdbc.update("INSERT INTO app.exam_mark VALUES(?,?,?,?,?)", t.tenantId, paper, student, s[2], s[3]);
        }
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        jdbc.execute("SHUTDOWN");
    }

    private void assignToSection(UUID user) {
        UUID profile = UUID.randomUUID(), assignment = UUID.randomUUID();
        jdbc.update("INSERT INTO app.staff_profile VALUES(?,?,?,'Teacher','ACTIVE')", t.tenantId, profile, user);
        jdbc.update("INSERT INTO app.staff_assignment VALUES(?,?,?,'ACTIVE')", t.tenantId, assignment, profile);
        jdbc.update("INSERT INTO app.class_teacher_assignment VALUES(?,?,?,NULL)", t.tenantId, section, assignment);
    }

    @Test
    void theApproverSeesEveryStudentsMarkAndWhoSentThem() {
        var marks = t.inbox.getApprovalRequest(t.tenantId, request.getId().getApprovalRequestId(), t.as(classTeacher))
                .subject().examMarks();
        assertThat(marks.subject()).isEqualTo("English");
        assertThat(marks.section()).isEqualTo("LKG-A");
        assertThat(marks.submittedBy()).isEqualTo("Sender Name");
        assertThat(marks.maxMarks()).isEqualByComparingTo("50");
        assertThat(marks.students()).extracting(s -> s.studentName() + ":" + s.absent()).containsExactly("Asha:false", "Ravi:true");
        assertThat(marks.students().get(0).marks()).isEqualByComparingTo("44");
    }

    @Test
    void anAssignedClassTeacherWithOnlyTheTeacherRoleSeesAndApprovesTheMarks() {
        assignToSection(classTeacher);
        var me = t.as(classTeacher);
        assertThat(t.inbox.listPendingApprovals(t.tenantId, me).items()).hasSize(1);
        t.inbox.decideApproval(t.tenantId, request.getId().getApprovalRequestId(),
                new DecideApprovalRequestDto((short) 1, "APPROVED", null, null), me);
        assertThat(request.getCurrentStepNo()).isEqualTo((short) 2);
    }

    @Test
    void beingNamedOnTheStepIsNotEnoughOnceTheClassTeacherChanged() {
        assignToSection(UUID.randomUUID());
        var me = t.as(classTeacher);
        assertThat(t.inbox.listPendingApprovals(t.tenantId, me).items()).isEmpty();
        assertThatThrownBy(() -> t.inbox.decideApproval(t.tenantId, request.getId().getApprovalRequestId(),
                new DecideApprovalRequestDto((short) 1, "APPROVED", null, null), me)).isInstanceOf(UnauthorizedException.class);
    }
}
