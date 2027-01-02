package com.edu360.api.studentleave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edu360.api.approval.ApprovalNotifier;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.studentleave.dto.LeaveApplicantResponse;
import com.edu360.api.studentleave.dto.StudentLeaveCancelRequest;
import com.edu360.api.studentleave.dto.StudentLeaveCreateRequest;
import com.edu360.api.studentleave.dto.StudentLeaveResponse;
import com.edu360.api.tenant.IsolationMode;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** Apply validations, who may apply, the chain written on apply, and cancel. */
class StudentLeaveServiceTest {
    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final UUID INSTITUTION = UUID.randomUUID();
    private static final UUID ENROLLMENT = UUID.randomUUID();
    private static final UUID STUDENT = UUID.randomUUID();
    private static final UUID MENTOR = UUID.randomUUID();
    private static final UUID HOD = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);

    private JdbcTemplate jdbc;
    private PermissionEvaluatorService permissions;
    private ApprovalRequestRepository requests;
    private ApprovalStepRepository steps;
    private ApprovalNotifier notifier;
    private StudentLeaveService service;
    private final TenantPrincipal principal = new TenantPrincipal(TENANT, USER, UserType.GUARDIAN, "Parent", false);

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        permissions = mock(PermissionEvaluatorService.class);
        requests = mock(ApprovalRequestRepository.class);
        steps = mock(ApprovalStepRepository.class);
        notifier = mock(ApprovalNotifier.class);
        service = new StudentLeaveService(jdbc, permissions, requests, steps);
        service.setNotifier(notifier);
        when(permissions.ownScope(any())).thenReturn(RbacScope.institution(INSTITUTION));
        when(permissions.can(any(), eq("STUDENT_LEAVE_APPLY"), any(), any())).thenReturn(PermissionDecision.allow());
        TenantContext.set(TENANT, IsolationMode.SHARED, null, "LIST", Set.of(INSTITUTION), "PARENT_COLLEGE", ScopeType.INSTITUTION);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private void applicants(LeaveApplicantResponse... rows) {
        when(jdbc.query(eq(StudentLeaveService.APPLICANTS_SQL), ArgumentMatchers.<RowMapper<LeaveApplicantResponse>>any(),
                any(), any(), any(), any(), any())).thenReturn(List.of(rows));
    }

    private static LeaveApplicantResponse child(String type) {
        return new LeaveApplicantResponse(STUDENT, ENROLLMENT, "Asha", "BSc · Sem 1 · A", INSTITUTION, type);
    }

    private static StudentLeaveCreateRequest req(LocalDate from, LocalDate to, String unit, String reason) {
        return new StudentLeaveCreateRequest(ENROLLMENT, from, to, unit, reason, null, null);
    }

    // ------------------------------------------------------------ validation

    private static void assertRule(StudentLeaveCreateRequest r, String code, String field) {
        String unit = r.unit() == null ? "FULL_DAY" : r.unit();
        assertThatThrownBy(() -> StudentLeaveService.validate(r, unit, r.reason() == null ? "" : r.reason().trim(), TODAY))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(code);
                    assertThat(e.getFieldName()).isEqualTo(field);
                });
    }

    @Test
    void validationRules() {
        assertRule(req(TODAY.plusDays(2), TODAY.plusDays(1), "FULL_DAY", "Family function"), "INVALID_LEAVE_DATES", "toDate");
        assertRule(req(TODAY, TODAY.plusDays(1), "HALF_DAY", "Doctor visit"), "HALF_DAY_SINGLE_DATE", "toDate");
        assertRule(req(TODAY.minusDays(3), TODAY.minusDays(1), "FULL_DAY", "Was unwell"), "LEAVE_IN_PAST", "toDate");
        assertRule(req(TODAY, TODAY, "FULL_DAY", "flu"), "INVALID_LEAVE_REASON", "reason");
        assertRule(req(TODAY, TODAY, "FULL_DAY", "x".repeat(501)), "INVALID_LEAVE_REASON", "reason");
        assertRule(req(TODAY, TODAY, "PERIOD", "Doctor visit"), "INVALID_LEAVE_UNIT", "unit");
        // Allowed: started yesterday, ends today; a half day on one date.
        StudentLeaveService.validate(req(TODAY.minusDays(1), TODAY, "FULL_DAY", "Was unwell"), "FULL_DAY", "Was unwell", TODAY);
        StudentLeaveService.validate(req(TODAY, TODAY, "HALF_DAY", "Doctor visit"), "HALF_DAY", "Doctor visit", TODAY);
    }

    // ------------------------------------------------------------ applicants

    @Test
    void applicantsEmptyWhenTheActiveRoleCannotApply() {
        when(permissions.can(any(), eq("STUDENT_LEAVE_APPLY"), any(), any()))
                .thenReturn(PermissionDecision.deny("ACTION_NOT_GRANTED", "no"));
        assertThat(service.applicants(TENANT, principal)).isEmpty();
        verify(jdbc, never()).query(eq(StudentLeaveService.APPLICANTS_SQL), ArgumentMatchers.<RowMapper<LeaveApplicantResponse>>any(),
                any(), any(), any(), any(), any());
    }

    @Test
    void applicantsLimitedToTheActiveRolesInstitution() {
        LeaveApplicantResponse other = new LeaveApplicantResponse(UUID.randomUUID(), UUID.randomUUID(), "Ravi", "5-A",
                UUID.randomUUID(), "SCHOOL");
        applicants(child("COLLEGE"), other);
        assertThat(service.applicants(TENANT, principal)).containsExactly(child("COLLEGE"));
    }

    @Test
    void schoolStudentsAreNeverListedAsSelf() {
        // The SQL lists a student themself only when their institution is a COLLEGE.
        assertThat(StudentLeaveService.APPLICANTS_SQL).contains("(NOT who.self OR i.institution_type='COLLEGE')")
                .contains("l.status='ACTIVE' AND l.is_primary")
                .contains("e.outcome='IN_PROGRESS' AND e.ended_on IS NULL");
    }

    // ------------------------------------------------------------ apply

    @Test
    void applyForAnUnlinkedStudentLooksMissing() {
        applicants();
        assertThatThrownBy(() -> service.apply(TENANT, principal, req(TODAY, TODAY, "FULL_DAY", "Family function"), TODAY))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(requests, never()).saveAndFlush(any());
    }

    @Test
    void applyNeedsTheApplyAction() {
        org.mockito.Mockito.doThrow(new UnauthorizedException("denied")).when(permissions)
                .authorize(any(), eq("STUDENT_LEAVE_APPLY"), any(), any());
        assertThatThrownBy(() -> service.apply(TENANT, principal, req(TODAY, TODAY, "FULL_DAY", "Family function"), TODAY))
                .isInstanceOf(UnauthorizedException.class);
    }

    private void stubApplyWorld(int schoolDays, int overlaps) {
        applicants(child("COLLEGE"));
        when(jdbc.queryForObject(eq("SELECT app.fn_student_leave_school_days(?,?,?,?)"), eq(Integer.class),
                any(), any(), any(), any())).thenReturn(schoolDays);
        when(jdbc.queryForObject(argThat((String s) -> s != null && s.contains("FROM app.leave_request")
                && s.contains("count(*)")), eq(Integer.class), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(overlaps);
        UUID leaveType = UUID.randomUUID();
        when(jdbc.query(argThat((String s) -> s != null && s.contains("SELECT leave_type_id FROM app.leave_type")),
                ArgumentMatchers.<RowMapper<UUID>>any(), any(), any())).thenReturn(List.of(leaveType));
        when(jdbc.query(argThat((String s) -> s != null && s.contains("app.mentor_assignment")),
                ArgumentMatchers.<RowMapper<UUID>>any(), any(), any(), any())).thenReturn(List.of(MENTOR));
        when(jdbc.query(argThat((String s) -> s != null && s.contains("d.hod_staff_assignment_id")),
                ArgumentMatchers.<RowMapper<UUID>>any(), any(), any(), any())).thenReturn(List.of(HOD));
        when(jdbc.query(argThat((String s) -> s != null && s.contains("lr.leave_request_id=?") && s.contains("waiting_role")),
                ArgumentMatchers.<RowMapper<StudentLeaveResponse>>any(), any(), any()))
                .thenReturn(List.of(new StudentLeaveResponse(UUID.randomUUID(), STUDENT, "Asha", "BSc · Sem 1 · A",
                        TODAY, TODAY.plusDays(3), "FULL_DAY", BigDecimal.valueOf(schoolDays), "Family function",
                        "PENDING", "With the mentor", null, Instant.now())));
    }

    @Test
    void collegeThreeSchoolDaysWritesMentorThenHodAndNotifiesTheMentor() {
        stubApplyWorld(3, 0);
        StudentLeaveResponse out = service.apply(TENANT, principal,
                req(TODAY, TODAY.plusDays(3), "FULL_DAY", "  Family function  "), TODAY);

        assertThat(out.status()).isEqualTo("PENDING");
        ArgumentCaptor<ApprovalRequest> approval = ArgumentCaptor.forClass(ApprovalRequest.class);
        verify(requests).saveAndFlush(approval.capture());
        assertThat(approval.getValue().getProcessCode()).isEqualTo("STUDENT_LEAVE_COLLEGE");
        assertThat(approval.getValue().getSubjectType()).isEqualTo("LEAVE_REQUEST");
        assertThat(approval.getValue().getRequestedByUserId()).isEqualTo(USER);
        assertThat(approval.getValue().getRequesterActiveRole()).isEqualTo("PARENT_COLLEGE");
        ArgumentCaptor<ApprovalStep> written = ArgumentCaptor.forClass(ApprovalStep.class);
        verify(steps, times(2)).saveAndFlush(written.capture());
        assertThat(written.getAllValues()).extracting(ApprovalStep::getApproverRoleCode)
                .containsExactly("MENTOR", "HEAD_OF_DEPARTMENT");
        assertThat(written.getAllValues()).extracting(ApprovalStep::getApproverUserId).containsExactly(MENTOR, HOD);
        // The leave row: PENDING, 3 school days, trimmed reason, no half-day part.
        ArgumentCaptor<Object[]> insert = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(argThat((String s) -> s != null && s.contains("INSERT INTO app.leave_request")),
                (Object[]) insert.capture());
        List<Object> args = flatten(new ArrayList<Object>(insert.getAllValues()));
        assertThat(args).contains("Family function", BigDecimal.valueOf(3), "STUDENT_LEAVE_COLLEGE", ENROLLMENT);
        assertThat(args.get(7)).isNull();
        verify(notifier).notifyStep(eq(TENANT), any(ApprovalRequest.class), argThat(s -> MENTOR.equals(s.getApproverUserId())));
    }

    @Test
    void halfDayCountsAsHalfAndDefaultsToTheFirstHalf() {
        stubApplyWorld(1, 0);
        service.apply(TENANT, principal, req(TODAY, TODAY, "HALF_DAY", "Doctor visit"), TODAY);
        ArgumentCaptor<Object[]> insert = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(argThat((String s) -> s != null && s.contains("INSERT INTO app.leave_request")),
                (Object[]) insert.capture());
        List<Object> args = flatten(new ArrayList<Object>(insert.getAllValues()));
        assertThat(args).contains(new BigDecimal("0.5"), "FIRST_HALF");
        ArgumentCaptor<ApprovalStep> written = ArgumentCaptor.forClass(ApprovalStep.class);
        verify(steps, times(1)).saveAndFlush(written.capture());
        assertThat(written.getValue().getApproverRoleCode()).isEqualTo("MENTOR");
    }

    @Test
    void overlappingLeaveIsRefusedWithAClearMessage() {
        stubApplyWorld(2, 1);
        assertThatThrownBy(() -> service.apply(TENANT, principal, req(TODAY, TODAY.plusDays(1), "FULL_DAY", "Family function"), TODAY))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo("LEAVE_DATE_OVERLAP");
                    assertThat(e.getMessage()).contains("already pending or approved");
                });
        verify(requests, never()).saveAndFlush(any());
    }

    @Test
    void datesWithNoSchoolDayAreRefused() {
        stubApplyWorld(0, 0);
        assertThatThrownBy(() -> service.apply(TENANT, principal, req(TODAY, TODAY, "FULL_DAY", "Family function"), TODAY))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo("NO_SCHOOL_DAYS"));
    }

    // ------------------------------------------------------------ cancel

    private void leaveRow(String status, UUID requestedBy, UUID student) {
        Map<String, Object> row = new HashMap<>();
        row.put("status", status);
        row.put("requested_by_user_id", requestedBy);
        row.put("approval_request_id", UUID.randomUUID());
        row.put("process_code", "STUDENT_LEAVE_SCHOOL");
        row.put("student_profile_id", student);
        when(jdbc.queryForMap(argThat((String s) -> s != null && s.contains("FOR UPDATE OF lr")), any(UUID.class), any(UUID.class))).thenReturn(row);
    }

    @Test
    void cancelOnlyWhilePending() {
        leaveRow("APPROVED", USER, STUDENT);
        assertThatThrownBy(() -> service.cancel(TENANT, principal, UUID.randomUUID(), new StudentLeaveCancelRequest("Plans changed")))
                .isInstanceOfSatisfying(BusinessRuleViolationException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo("LEAVE_NOT_CANCELLABLE"));
        verify(jdbc, never()).update(argThat((String s) -> s != null && s.contains("UPDATE app.approval_request")), any(Object[].class));
    }

    @Test
    void someoneElsesLeaveLooksMissing() {
        leaveRow("PENDING", UUID.randomUUID(), UUID.randomUUID());
        applicants(child("SCHOOL"));
        assertThatThrownBy(() -> service.cancel(TENANT, principal, UUID.randomUUID(), null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void cancelOwnPendingLeaveCancelsTheApprovalToo() {
        UUID leaveId = UUID.randomUUID();
        leaveRow("PENDING", UUID.randomUUID(), STUDENT); // applied by the student, cancelled by the parent
        applicants(child("COLLEGE"));
        when(jdbc.query(argThat((String s) -> s != null && s.contains("waiting_role")),
                ArgumentMatchers.<RowMapper<StudentLeaveResponse>>any(), any(), any()))
                .thenReturn(List.of(new StudentLeaveResponse(leaveId, STUDENT, "Asha", "A", TODAY, TODAY, "FULL_DAY",
                        BigDecimal.ONE, "Family function", "CANCELLED", null, "Cancelled: Plans changed", Instant.now())));

        StudentLeaveResponse out = service.cancel(TENANT, principal, leaveId, new StudentLeaveCancelRequest("Plans changed"));

        assertThat(out.status()).isEqualTo("CANCELLED");
        verify(jdbc).update(argThat((String s) -> s != null && s.contains("UPDATE app.leave_request SET status='CANCELLED'")),
                any(), any(), any(), any());
        verify(jdbc).update(argThat((String s) -> s != null && s.contains("UPDATE app.approval_step SET decision='SKIPPED'")),
                eq("Cancelled: Plans changed"), any(), any(), any());
        verify(jdbc).update(argThat((String s) -> s != null && s.contains("UPDATE app.approval_request SET status='CANCELLED'")),
                any(), any(), any());
        verify(permissions).authorize(any(), eq("LEAVE_CANCEL_OWN"), any(), any());
    }

    private static List<Object> flatten(List<Object> captured) {
        List<Object> out = new ArrayList<>();
        for (Object o : captured) {
            if (o instanceof Object[] arr) out.addAll(java.util.Arrays.asList(arr));
            else out.add(o);
        }
        return out;
    }
}
