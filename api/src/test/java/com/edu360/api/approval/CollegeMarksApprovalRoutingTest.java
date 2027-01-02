package com.edu360.api.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import com.edu360.api.approval.dto.DecideApprovalRequestDto;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.TenantContext;

/**
 * UD-47: college and outside marks go to the Head of Department who owns the paper, then the Principal; and requests
 * saved with the old word "Principal" stay decidable. Real evaluator, routing, scope and inbox; only storage is in memory.
 */
class CollegeMarksApprovalRoutingTest {
    private final ApprovalTestWorld t = new ApprovalTestWorld();
    private final UUID college = t.institution("COLLEGE", "ACTIVE"), school = t.institution("SCHOOL", "ACTIVE");
    private final UUID physics = UUID.randomUUID(), arts = UUID.randomUUID();
    private final List<ApprovalRequest> applied = new ArrayList<>();
    private UUID hod, artsHod, principal, teacher;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void people() {
        hod = department("HOD", physics);
        artsHod = department("Arts HOD", arts);
        principal = t.staff("Principal", "PRINCIPAL_COLLEGE", ScopeType.INSTITUTION, college);
        teacher = t.staff("Teacher", "ASSISTANT_PROFESSOR", ScopeType.INSTITUTION, college);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(contains("exam_paper_submission"), any(RowMapper.class), any(Object[].class))).thenReturn(List.of(physics));
        t.scopeResolver.setJdbcTemplate(jdbc);
        t.inbox.setOutcomeHandlers(List.of(new ApprovalOutcomeHandler() {
            @Override public boolean supports(ApprovalRequest request) { return true; }
            @Override public void apply(UUID tenantId, ApprovalRequest request, boolean approved, UUID actor) { applied.add(request); }
        }));
    }

    @AfterEach
    void clear() { TenantContext.clear(); }

    private UUID department(String name, UUID department) {
        UUID user = t.w.user(name);
        t.w.assign(user, "HEAD_OF_DEPARTMENT", ScopeType.DEPARTMENT, college, department);
        t.staffAssignment(user, college, department);
        return user;
    }

    private ApprovalRequest marks(String process, UUID sender) {
        return t.request(process, "EXAM_PAPER_SUBMISSION", UUID.randomUUID(), college, sender, "HEAD_OF_DEPARTMENT", "PRINCIPAL_COLLEGE");
    }

    private HttpStatus decide(UUID user, ApprovalRequest request, int step) {
        try {
            TenantPrincipal who = t.as(user);
            t.inbox.decideApproval(t.tenantId, request.getId().getApprovalRequestId(), new DecideApprovalRequestDto((short) step, "APPROVED", null, null), who);
            return HttpStatus.OK;
        } catch (RuntimeException e) {
            return ApprovalTestWorld.statusOf(e);
        }
    }

    private int waitingFor(UUID user) {
        TenantPrincipal who = t.as(user);
        return t.inbox.listPendingApprovals(t.tenantId, who).items().size();
    }

    @Test
    void eachStepChecksItsOwnAction() {
        for (String process : List.of("MARKS_COLLEGE", "MARKS_EXTERNAL")) {
            ApprovalRequest request = marks(process, teacher);
            assertThat(ApprovalInboxService.resolveApprovalAction(request, t.step(request, 1))).isEqualTo("MARKS_APPROVE_HOD");
            assertThat(ApprovalInboxService.resolveApprovalAction(request, t.step(request, 2))).isEqualTo("MARKS_APPROVE_PRINCIPAL");
        }
    }

    @Test
    void thePapersOwnHeadOfDepartmentDecidesFirstThenThePrincipal() {
        ApprovalRequest request = marks("MARKS_COLLEGE", teacher);
        assertThat(waitingFor(hod)).isEqualTo(1);
        assertThat(waitingFor(artsHod)).isZero();
        assertThat(waitingFor(principal)).isZero();
        assertThat(decide(artsHod, request, 1)).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(decide(principal, request, 1)).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(decide(teacher, request, 1)).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(decide(hod, request, 1)).isEqualTo(HttpStatus.OK);
        assertThat(applied).isEmpty();
        assertThat(decide(hod, request, 2)).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(decide(principal, request, 2)).isEqualTo(HttpStatus.OK);
        assertThat(applied).containsExactly(request);
    }

    /** NB-17: the stand-in posts of a standalone college use the same right; any other role on the step is denied. */
    @Test
    void managementAndTheGoverningBodyMayTakeTheFinalStepAndNobodyElse() {
        for (String role : List.of("MANAGEMENT", "GOVERNING_BODY_APPROVER")) {
            UUID person = t.staff(role, role, ScopeType.TENANT, null);
            ApprovalRequest request = t.request("MARKS_COLLEGE", "EXAM_PAPER_SUBMISSION", UUID.randomUUID(), college, teacher, "HEAD_OF_DEPARTMENT", role);
            assertThat(ApprovalInboxService.resolveApprovalAction(request, t.step(request, 2))).isEqualTo("MARKS_APPROVE_PRINCIPAL");
            assertThat(decide(hod, request, 1)).isEqualTo(HttpStatus.OK);
            assertThat(decide(person, request, 2)).isEqualTo(HttpStatus.FORBIDDEN); // the register alone gives neither post the right
            t.w.grant(t.w.standardRole(role), "MARKS_APPROVE_PRINCIPAL"); // what sql/173 does in a standalone college
            assertThat(waitingFor(person)).isEqualTo(1);
            assertThat(decide(person, request, 2)).isEqualTo(HttpStatus.OK);
        }
        ApprovalRequest odd = t.request("MARKS_COLLEGE", "EXAM_PAPER_SUBMISSION", UUID.randomUUID(), college, teacher, "HEAD_OF_DEPARTMENT", "LIBRARIAN");
        assertThat(ApprovalInboxService.resolveApprovalAction(odd, t.step(odd, 2))).isNull();
    }

    @Test
    void nobodyApprovesMarksTheySent() {
        assertThat(decide(hod, marks("MARKS_COLLEGE", hod), 1)).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(applied).isEmpty();
    }

    @Test
    void aRequestSavedForPrincipalGoesToTheRealPrincipalOfThatInstitution() {
        UUID schoolPrincipal = t.staff("School Principal", "SCHOOL_PRINCIPAL", ScopeType.INSTITUTION, school);
        ApprovalRequest inCollege = t.request("ATTENDANCE_BULK_UPLOAD", "ATTENDANCE_BULK_UPLOAD", UUID.randomUUID(), college, teacher, "Principal");
        ApprovalRequest inSchool = t.request("ATTENDANCE_BULK_UPLOAD", "ATTENDANCE_BULK_UPLOAD", UUID.randomUUID(), school, teacher, "Principal");
        assertThat(ApprovalRouting.principalRole("SCHOOL")).isEqualTo("SCHOOL_PRINCIPAL");
        assertThat(ApprovalRouting.principalRole("COLLEGE")).isEqualTo("PRINCIPAL_COLLEGE");
        assertThat(routed(principal, "PRINCIPAL_COLLEGE", inCollege)).isTrue();
        assertThat(routed(schoolPrincipal, "SCHOOL_PRINCIPAL", inSchool)).isTrue();
        assertThat(routed(hod, "HEAD_OF_DEPARTMENT", inCollege)).isFalse();
        assertThat(routed(principal, "PRINCIPAL_COLLEGE", inSchool)).isFalse();
    }

    private boolean routed(UUID user, String role, ApprovalRequest request) {
        t.as(user);
        return t.routing.route(t.tenantId, user, role, request, t.step(request, 1)).isPresent();
    }
}
