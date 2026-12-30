package com.edu360.api.academic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.time.TenantClock;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;

/** Exams bug log of 25 Dec 2026: EX-01, 02, 03, 05, 06, 14 and 16. */
class ExamCycleRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 25);
    private final UUID tenant = UUID.randomUUID(), institution = UUID.randomUUID(), session = UUID.randomUUID(),
            cycle = UUID.randomUUID(), paper = UUID.randomUUID(), offering = UUID.randomUUID();
    private final TenantPrincipal actor = new TenantPrincipal(tenant, UUID.randomUUID(), null, "School Admin", false);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PermissionEvaluatorService permissions = mock(PermissionEvaluatorService.class);
    private ExaminationService service;

    @BeforeEach
    void setUp() {
        service = new ExaminationService(jdbc, permissions);
        TenantClock clock = mock(TenantClock.class);
        when(clock.today(tenant)).thenReturn(TODAY);
        service.setTenantClock(clock);
        when(jdbc.queryForList(contains("FROM app.academic_session"), any(Object[].class))).thenReturn(List.of(Map.of(
                "session_label", "2026-27", "start_date", Date.valueOf("2026-06-01"), "end_date", Date.valueOf("2027-04-30"))));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        when(permissions.can(any(), anyString(), any(), any())).thenReturn(PermissionDecision.allow());
    }

    private ExaminationService.ExamCycleRequest newCycle(String start, String end) {
        return new ExaminationService.ExamCycleRequest(institution, session, null, "Mid-term", "INTERNAL",
                LocalDate.parse(start), LocalDate.parse(end));
    }

    private void cycleIs(String status) {
        when(jdbc.queryForList(contains("FROM app.exam_cycle"), any(Object[].class))).thenReturn(List.of(Map.of(
                "institution_id", institution, "academic_session_id", session, "status", status, "row_version", 3)));
    }

    private ExaminationService.ExamScheduleRequest newPaper(String start, String end, String max, String pass) {
        return new ExaminationService.ExamScheduleRequest(cycle, offering, LocalDate.of(2027, 1, 5), LocalTime.parse(start),
                LocalTime.parse(end), new BigDecimal(max), new BigDecimal(pass), null);
    }

    private static String field(Throwable error) { return ((BusinessRuleViolationException) error).getFieldName(); }

    @ParameterizedTest
    @CsvSource({"2031-01-01,2031-01-10,startDate", "2026-05-20,2026-06-10,startDate", "2027-04-20,2027-05-05,endDate"})
    void aCycleOutsideTheAcademicYearIsRefusedOnTheWrongDate(String start, String end, String field) {
        assertThatThrownBy(() -> service.createCycle(tenant, actor, newCycle(start, end)))
                .hasMessageContaining("1 June 2026 to 30 April 2027")
                .satisfies(e -> assertThat(field(e)).isEqualTo(field));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void aCycleOnTheFirstAndLastDayOfTheYearIsAllowed() {
        service.createCycle(tenant, actor, newCycle("2026-06-01", "2027-04-30"));
        verify(jdbc).update(contains("INSERT INTO app.exam_cycle"), any(Object[].class));
    }

    @Test
    void theSameCycleNameTwiceInOneYearIsRefused() {
        when(jdbc.queryForObject(contains("lower(btrim(cycle_name))"), eq(Integer.class), any(Object[].class))).thenReturn(1);
        assertThatThrownBy(() -> service.createCycle(tenant, actor, newCycle("2027-01-01", "2027-01-10")))
                .hasMessageContaining("already exists").satisfies(e -> assertThat(field(e)).isEqualTo("name"));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void aLockedCycleSaysItIsLockedInsteadOfNotFound() {
        cycleIs("PENDING_APPROVAL");
        assertThatThrownBy(() -> service.schedule(tenant, actor, newPaper("09:00", "12:00", "50", "20")))
                .asInstanceOf(type(BusinessRuleViolationException.class))
                .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo("EXAM_CYCLE_LOCKED"))
                .satisfies(e -> assertThat(e).hasMessageContaining("waiting for approval"));
    }

    @ParameterizedTest
    @CsvSource({"12:00,09:00,50,20,endTime", "09:00,09:00,50,20,endTime", "09:00,12:00,50,80,passMarks",
            "09:00,12:00,0,0,maxMarks", "09:00,12:00,50.555,20,maxMarks"})
    void aWrongPaperNamesTheFieldToCorrect(String start, String end, String max, String pass, String field) {
        cycleIs("DRAFT");
        assertThatThrownBy(() -> service.schedule(tenant, actor, newPaper(start, end, max, pass)))
                .isInstanceOf(BusinessRuleViolationException.class).satisfies(e -> assertThat(field(e)).isEqualTo(field));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @ParameterizedTest
    @CsvSource({"PENDING_APPROVAL", "SCHEDULED", "COMPLETED"})
    void onlyADraftCycleCanBeDeleted(String status) {
        cycleIs(status);
        assertThatThrownBy(() -> service.deleteCycle(tenant, actor, cycle, 3)).isInstanceOf(BusinessRuleViolationException.class);
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void deletingADraftRemovesItsPapersAndInvigilators() {
        cycleIs("DRAFT");
        service.deleteCycle(tenant, actor, cycle, 3);
        verify(jdbc).update(contains("DELETE FROM app.exam_invigilator"), any(Object[].class));
        verify(jdbc).update(contains("DELETE FROM app.exam_schedule"), any(Object[].class));
        verify(jdbc).update(contains("DELETE FROM app.exam_cycle"), any(Object[].class));
    }

    @Test
    void aStaleVersionIsRefused() {
        cycleIs("DRAFT");
        assertThatThrownBy(() -> service.deleteCycle(tenant, actor, cycle, 2)).hasMessageContaining("Someone else changed this");
    }

    @Test
    void aPaperWithMarksCannotBeRemoved() {
        cycleIs("DRAFT");
        when(jdbc.queryForList(contains("FROM app.exam_schedule"), any(Object[].class))).thenReturn(List.of(Map.of(
                "exam_cycle_id", cycle, "course_offering_id", offering, "row_version", 1)));
        when(jdbc.queryForObject(contains("FROM app.exam_mark"), eq(Integer.class), any(Object[].class))).thenReturn(1);
        assertThatThrownBy(() -> service.deleteSchedule(tenant, actor, paper, 1)).hasMessageContaining("Marks have already been entered");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    private void paperOn(LocalDate date) {
        Map<String, Object> row = new HashMap<>();
        row.put("institution_id", institution);
        row.put("course_offering_id", offering);
        row.put("class_id", UUID.randomUUID());
        row.put("academic_session_id", session);
        row.put("exam_date", Date.valueOf(date));
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(row);
        when(jdbc.queryForObject(contains("subject_allocation"), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(contains("count(*) FROM app.student_enrollment"), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(contains("max_marks"), eq(BigDecimal.class), any(Object[].class))).thenReturn(new BigDecimal("50"));
    }

    private void enter(String marks) {
        service.enterMarks(tenant, actor, new ExaminationService.MarksEntryRequest(paper, UUID.randomUUID(), new BigDecimal(marks), false, null));
    }

    @Test
    void marksAreRefusedBeforeTheExamDayAndAcceptedOnIt() {
        paperOn(TODAY.plusDays(1));
        assertThatThrownBy(() -> enter("40")).hasMessageContaining("26 December 2026").hasMessageContaining("from that day");
        verify(jdbc, never()).update(anyString(), any(Object[].class));

        paperOn(TODAY);
        enter("40");
        verify(jdbc).update(contains("INSERT INTO app.exam_mark"), any(Object[].class));
    }

    @Test
    void threeDecimalsAreRefusedNotRounded() {
        paperOn(TODAY);
        assertThatThrownBy(() -> enter("37.555")).hasMessageContaining("two decimal places");
        enter("37.550");
        verify(jdbc).update(contains("INSERT INTO app.exam_mark"), any(Object[].class));
    }

    @Test
    void noPaperCanBeAddedToAnApprovedTimetable() {
        var school = mock(com.edu360.api.approval.StandaloneSchoolApprovals.class);
        when(school.isStandaloneSchool(tenant)).thenReturn(true);
        service.setStandaloneSchoolApprovals(school);
        assertApprovedTimetableIsClosed();
    }

    @Test
    void theSameHoldsForAStandaloneCollege() {
        var college = mock(com.edu360.api.approval.StandaloneCollegeApprovals.class);
        when(college.isStandaloneCollege(tenant)).thenReturn(true);
        service.setStandaloneCollegeApprovals(college);
        assertApprovedTimetableIsClosed();
    }

    private void assertApprovedTimetableIsClosed() {
        cycleIs("SCHEDULED");
        assertThatThrownBy(() -> service.schedule(tenant, actor, newPaper("09:00", "12:00", "50", "20")))
                .asInstanceOf(type(BusinessRuleViolationException.class))
                .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo("EXAM_CYCLE_LOCKED"))
                .satisfies(e -> assertThat(e).hasMessageContaining("Create a new exam cycle"));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void aPublishedTimetableTakesNoMorePapers() {
        cycleIs("SCHEDULED");
        assertThatThrownBy(() -> service.schedule(tenant, actor, newPaper("09:00", "12:00", "50", "20")))
                .hasMessageContaining("published");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    private void signedInAs(String role) {
        com.edu360.api.tenant.TenantContext.set(tenant, com.edu360.api.tenant.IsolationMode.SHARED, null, "ALL", java.util.Set.of(), role,
                com.edu360.api.rbac.ScopeType.INSTITUTION, UUID.randomUUID(), false);
    }

    @org.junit.jupiter.api.AfterEach
    void signOut() { com.edu360.api.tenant.TenantContext.clear(); }

    @Test
    void publishingSchedulesADraftThatHasAPaper() {
        signedInAs("COLLEGE_ADMIN");
        cycleIs("DRAFT");
        when(jdbc.queryForObject(contains("FROM app.exam_schedule"), eq(Integer.class), any(Object[].class))).thenReturn(1);
        assertThat(service.publishCycle(tenant, actor, cycle)).containsEntry("status", "SCHEDULED");
        verify(jdbc).update(contains("SET status='SCHEDULED'"), any(Object[].class));
    }

    @ParameterizedTest
    @CsvSource({"SCHEDULED,EXAM_CYCLE_ALREADY_PUBLISHED", "PENDING_APPROVAL,EXAM_CYCLE_NOT_DRAFT", "COMPLETED,EXAM_CYCLE_NOT_DRAFT",
            "DRAFT,EXAM_TIMETABLE_EMPTY"})
    void publishingIsRefused(String status, String code) {
        signedInAs("COLLEGE_ADMIN");
        cycleIs(status);
        assertThatThrownBy(() -> service.publishCycle(tenant, actor, cycle))
                .asInstanceOf(type(BusinessRuleViolationException.class))
                .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo(code));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void aStandaloneCollegeCannotPublishPastItsApproval() {
        var college = mock(com.edu360.api.approval.StandaloneCollegeApprovals.class);
        when(college.isStandaloneCollege(tenant)).thenReturn(true);
        service.setStandaloneCollegeApprovals(college);
        cycleIs("DRAFT");
        assertThatThrownBy(() -> service.publishCycle(tenant, actor, cycle)).hasMessageContaining("Send for approval");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }
}
