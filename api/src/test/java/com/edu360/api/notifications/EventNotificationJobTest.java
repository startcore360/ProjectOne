package com.edu360.api.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import com.edu360.api.approval.ApprovalNotifier;
import com.edu360.api.platformops.TenantSystemActorProvisioner;
import com.edu360.api.selfservice.InAppNotifier;
import com.edu360.api.tenant.TenantRepository;

class EventNotificationJobTest {

    private static final String GROUP_STUDENTS = "SELECT DISTINCT sp.user_account_id FROM app.student_enrollment se";
    private static final String GROUP_GUARDIANS = "SELECT DISTINCT gp.user_account_id FROM app.student_enrollment se";
    private static final String DEPT_STAFF = "FROM app.staff_profile st";

    private final UUID tenant = UUID.randomUUID();
    private final UUID institution = UUID.randomUUID();
    private final UUID actor = UUID.randomUUID();
    private final UUID author = UUID.randomUUID();
    private final UUID noticeId = UUID.randomUUID();
    /** Returned by every recipient query that a group notice must not use (whole institution, all staff, ...). */
    private final UUID outsider = UUID.randomUUID();
    private final UUID student = UUID.randomUUID();
    private final UUID guardian = UUID.randomUUID();
    private final UUID deptStaff = UUID.randomUUID();

    private JdbcTemplate jdbc;
    private InAppNotifier notifier;
    private EventNotificationJob job;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        notifier = mock(InAppNotifier.class);
        job = new EventNotificationJob(mock(TenantRepository.class), mock(TenantSystemActorProvisioner.class), jdbc,
                notifier, mock(ApprovalNotifier.class), mock(com.edu360.api.tenant.StandaloneSchoolPolicy.class));
    }

    @Test
    void aTenantWithNothingNewSendsNothingAndDoesNotFail() {
        assertEquals(0, job.sweep(UUID.randomUUID(), UUID.randomUUID()));
        verifyNoInteractions(notifier);
    }

    private void publishedNotice(String kind, UUID audienceId) {
        Map<String, Object> row = new HashMap<>();
        row.put("id", noticeId);
        row.put("institution_id", institution);
        row.put("title", "Notice");
        row.put("is_urgent", false);
        row.put("audience_kind", kind);
        row.put("audience_id", audienceId);
        row.put("created_by", author);
        when(jdbc.queryForList(argThat((String s) -> s != null && s.contains("FROM app.notice_bulletin")),
                any(Object[].class))).thenReturn(List.of(row));
        // Every recipient query answers "outsider" unless it is one of the group queries below.
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of(outsider));
        when(jdbc.query(argThat((String s) -> s != null && s.contains(GROUP_STUDENTS)), any(RowMapper.class),
                any(Object[].class))).thenReturn(List.of(student));
        when(jdbc.query(argThat((String s) -> s != null && s.contains(GROUP_GUARDIANS)), any(RowMapper.class),
                any(Object[].class))).thenReturn(List.of(guardian));
        when(jdbc.query(argThat((String s) -> s != null && s.contains(DEPT_STAFF)), any(RowMapper.class),
                any(Object[].class))).thenReturn(List.of(deptStaff));
    }

    private List<UUID> noticeRecipients() {
        ArgumentCaptor<UUID> to = ArgumentCaptor.forClass(UUID.class);
        verify(notifier, atLeast(0)).notify(eq(tenant), to.capture(), any(), eq("NOTICE_PUBLISHED"), any(), any(),
                any(), any(), any(), any(), any());
        return to.getAllValues();
    }

    /** FN-48: a group notice reaches only that group's students and their ACTIVE-linked parents. */
    @ParameterizedTest
    @CsvSource({"CLASS,sec.class_id", "PROGRAM,pr.program_id", "SEMESTER,sem.semester_id"})
    void groupNoticeGoesOnlyToStudentsAndParentsOfThatGroup(String kind, String column) {
        UUID group = UUID.randomUUID();
        publishedNotice(kind, group);

        job.sweep(tenant, actor);

        assertThat(noticeRecipients()).containsExactlyInAnyOrder(student, guardian);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc, atLeast(2)).query(sql.capture(), any(RowMapper.class), eq(tenant), eq(institution), eq(group));
        assertThat(sql.getAllValues()).allSatisfy(s -> assertThat(s).contains(
                "se.institution_id=?", "se.outcome='IN_PROGRESS'", column + "=?"));
        assertThat(sql.getAllValues()).anySatisfy(s -> assertThat(s).contains("l.status='ACTIVE'"));
        verify(jdbc, never()).query(argThat((String s) -> s != null && s.contains(DEPT_STAFF)), any(RowMapper.class),
                any(Object[].class));
    }

    @Test
    void departmentNoticeAlsoReachesStaffAssignedToThatDepartmentButNotTheWholeInstitution() {
        UUID department = UUID.randomUUID();
        publishedNotice("DEPARTMENT", department);

        job.sweep(tenant, actor);

        assertThat(noticeRecipients()).containsExactlyInAnyOrder(student, guardian, deptStaff);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(argThat((String s) -> s != null && s.contains(DEPT_STAFF)), any(RowMapper.class),
                eq(tenant), eq(institution), eq(department));
        verify(jdbc, atLeast(2)).query(sql.capture(), any(RowMapper.class), eq(tenant), eq(institution), eq(department));
        assertThat(sql.getAllValues()).anySatisfy(s -> assertThat(s).contains("pr.department_id=?"));
        assertThat(sql.getAllValues()).anySatisfy(s -> assertThat(s).contains("sa.status='ACTIVE'", "sa.department_id=?"));
    }

    @Test
    void groupNoticeWithoutAGroupIdNotifiesNoOne() {
        publishedNotice("CLASS", null);

        job.sweep(tenant, actor);

        assertThat(noticeRecipients()).isEmpty();
    }

    @Test
    void institutionNoticeStillReachesEveryone() {
        publishedNotice("INSTITUTION", null);

        job.sweep(tenant, actor);

        assertThat(noticeRecipients()).containsExactly(outsider);
    }

    @Test
    void studentAndParentUsersAreNotNotifiedOfAStaffOnlyNotice() {
        publishedNotice("STAFF", null);

        job.sweep(tenant, actor);

        assertThat(noticeRecipients()).containsExactly(outsider); // staffUsers() answer only
        verify(jdbc, never()).query(argThat((String s) -> s != null && s.contains("FROM app.student_profile")),
                any(RowMapper.class), any(Object[].class));
        verify(jdbc, never()).query(argThat((String s) -> s != null && s.contains("app.student_guardian_link")),
                any(RowMapper.class), any(Object[].class));
    }

    /** TPA-29: parents (not students) are told about new homework, once per assignment and parent. */
    @Test
    void newHomeworkAlertsTheGuardiansOnly() {
        UUID assignment = UUID.randomUUID();
        Map<String, Object> work = new HashMap<>();
        work.put("assignment_id", assignment);
        work.put("institution_id", institution);
        work.put("section_id", UUID.randomUUID());
        work.put("title", "Fractions");
        work.put("subject_name", "Maths");
        work.put("due_on", java.sql.Date.valueOf("2027-01-05"));
        when(jdbc.queryForList(argThat((String s) -> s != null && s.contains("FROM app.assignment a")),
                any(Object[].class))).thenReturn(List.of(work));
        when(jdbc.queryForList(argThat((String s) -> s != null && s.contains("app.student_guardian_link")),
                any(Object[].class))).thenReturn(List.of(Map.of("user_account_id", guardian, "children", "Asha")));

        assertEquals(1, job.sweep(tenant, actor));

        verify(notifier).notify(tenant, guardian, institution, "HOMEWORK_PUBLISHED", "New homework: Maths: Fractions",
                "For Asha. Due on 5 Jan 2027. Open Homework to see it.", "ASSIGNMENT", assignment, actor, "NORMAL",
                "homework-" + assignment + "-" + guardian);
        org.mockito.Mockito.verifyNoMoreInteractions(notifier);
    }

    /** CT-19: the sweep closes "waiting for you" alerts of decided or moved-on requests; closing is not "sending". */
    @Test
    void decidedApprovalAlertsAreClosed() {
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        when(jdbc.update(argThat((String s) -> s != null && s.contains("No longer waiting")), eq(actor), eq(tenant)))
                .thenReturn(2);

        assertEquals(0, job.sweep(tenant, actor));

        verify(jdbc).update(sql.capture(), eq(actor), eq(tenant));
        assertThat(sql.getValue()).contains("read_at=COALESCE", "n.trigger_code='APPROVAL_WAITING'",
                "r.status<>'PENDING'", "r.current_step_no", "n.title NOT LIKE 'No longer waiting: %'");
        verifyNoInteractions(notifier);
    }
}
