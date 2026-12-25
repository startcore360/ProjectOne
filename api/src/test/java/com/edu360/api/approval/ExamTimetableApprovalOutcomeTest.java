package com.edu360.api.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.edu360.api.approval.dto.DecideApprovalRequestDto;
import com.edu360.api.rbac.RbacTestWorld;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.TenantContext;

/**
 * NEW-02 (retest 22 Dec): the Principal approved the exam timetable, the approval said APPROVED, but the
 * exam cycle stayed PENDING_APPROVAL because EXAM_TIMETABLE was not on the finaliser's list and its outcome
 * handler was never called. The real engine must now call the handler on approve and on reject.
 */
class ExamTimetableApprovalOutcomeTest {

    private static final String EXAM_SCHEDULE_APPROVE = "EXAM_SCHEDULE_APPROVE";

    static {
        RbacTestWorld.ACTIONS.putIfAbsent(EXAM_SCHEDULE_APPROVE,
                new RbacTestWorld.ActionRow(EXAM_SCHEDULE_APPROVE, true, null));
    }

    private ApprovalTestWorld t;
    private UUID inst;
    private UUID principal;
    private UUID admin;
    private final List<Boolean> outcomes = new ArrayList<>();

    @BeforeEach
    void setUp() {
        t = new ApprovalTestWorld();
        inst = t.institution("SCHOOL", "ACTIVE");
        principal = t.staff("Principal", "SCHOOL_PRINCIPAL", ScopeType.INSTITUTION, inst);
        admin = t.staff("Admin", "SCHOOL_ADMIN", ScopeType.INSTITUTION, inst);
        t.w.grant(t.w.standardRole("SCHOOL_PRINCIPAL"), EXAM_SCHEDULE_APPROVE);
        t.inbox.setOutcomeHandlers(List.of(new ApprovalOutcomeHandler() {
            @Override public boolean supports(ApprovalRequest request) {
                return "EXAM_TIMETABLE".equals(request.getProcessCode()) && "EXAM_CYCLE".equals(request.getSubjectType());
            }
            @Override public void apply(UUID tenantId, ApprovalRequest request, boolean approved, UUID actor) {
                outcomes.add(approved);
            }
        }));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private void decide(ApprovalRequest r, String decision, String remark) {
        t.inbox.decideApproval(t.tenantId, r.getId().getApprovalRequestId(),
                new DecideApprovalRequestDto((short) 1, decision, remark, null), t.as(principal));
    }

    @Test
    @DisplayName("Principal approves an exam timetable: the exam-cycle outcome handler runs with approved=true")
    void approvalRunsExamCycleHandler() {
        ApprovalRequest r = t.request("EXAM_TIMETABLE", "EXAM_CYCLE", UUID.randomUUID(), inst, admin, "SCHOOL_PRINCIPAL");

        decide(r, "APPROVED", null);

        assertThat(r.getStatus()).isEqualTo("APPROVED");
        assertThat(outcomes).containsExactly(true);
    }

    @Test
    @DisplayName("Principal rejects an exam timetable: the handler runs with approved=false (cycle back to draft)")
    void rejectionRunsExamCycleHandler() {
        ApprovalRequest r = t.request("EXAM_TIMETABLE", "EXAM_CYCLE", UUID.randomUUID(), inst, admin, "SCHOOL_PRINCIPAL");

        decide(r, "REJECTED", "Paper 3 clashes with the sports day");

        assertThat(r.getStatus()).isEqualTo("REJECTED");
        assertThat(outcomes).containsExactly(false);
    }

    @Test
    @DisplayName("RT-02c: the rejected step and its remark are written to the database before the outcome handler runs")
    void rejectedStepIsFlushedBeforeTheHandlerReadsIt() {
        ApprovalOutcomeHandler handler = mock(ApprovalOutcomeHandler.class);
        when(handler.supports(any())).thenReturn(true);
        t.inbox.setOutcomeHandlers(List.of(handler));
        ApprovalRequest r = t.request("EXAM_TIMETABLE", "EXAM_CYCLE", UUID.randomUUID(), inst, admin, "SCHOOL_PRINCIPAL");

        decide(r, "REJECTED", "Marks look too high, please re-check");

        InOrder order = inOrder(t.stepRepository, handler);
        order.verify(t.stepRepository).saveAndFlush(argThat(step -> "REJECTED".equals(step.getDecision())
                && "Marks look too high, please re-check".equals(step.getRemark())));
        order.verify(handler).apply(eq(t.tenantId), eq(r), eq(false), any());
    }
}
