package com.edu360.api.studentleave;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;

/**
 * WHAT: who may open the medical paper of a student leave (UD-54): the person who sent it, an approver of that
 * leave, and the College or School Admin of that institution. Nobody else, whatever other right they hold.
 *
 * WHY one class: the file download, the approval screen and the student leave list must give the same answer, and
 * the last two leave the file reference out completely when the answer is no.
 */
@Component
public class StudentLeavePaperAccess {
    static final String VIEW_ACTION = "STUDENT_LEAVE_VIEW";

    /** The student leave a file belongs to. */
    public record Paper(UUID leaveRequestId, UUID institutionId, UUID requestedByUserId, UUID approvalRequestId) {}

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final ApprovalRequestRepository approvalRequests;
    private final ApprovalStepRepository approvalSteps;
    private final ApprovalInboxService approvals;

    public StudentLeavePaperAccess(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            ApprovalRequestRepository approvalRequests, ApprovalStepRepository approvalSteps,
            @Lazy ApprovalInboxService approvals) {
        this.jdbc = Objects.requireNonNull(jdbc);
        this.permissions = Objects.requireNonNull(permissions);
        this.approvalRequests = Objects.requireNonNull(approvalRequests);
        this.approvalSteps = Objects.requireNonNull(approvalSteps);
        this.approvals = Objects.requireNonNull(approvals);
    }

    /** The student leave this file is attached to, or null when it is not a student leave paper. */
    public Paper paperOf(UUID tenantId, UUID fileId) {
        return jdbc.query("""
                SELECT leave_request_id,institution_id,requested_by_user_id,approval_request_id
                  FROM app.leave_request
                 WHERE tenant_id=? AND document_file_id=? AND for_enrollment_id IS NOT NULL
                 ORDER BY created_at DESC LIMIT 1
                """, rs -> rs.next() ? new Paper(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getObject(3, UUID.class), rs.getObject(4, UUID.class)) : null, tenantId, fileId);
    }

    public boolean mayOpen(UUID tenantId, UUID userId, Paper paper) {
        if (paper == null || userId == null) return false;
        return userId.equals(paper.requestedByUserId())
                || isInstitutionAdmin(tenantId, userId, paper.institutionId())
                || isApprover(tenantId, userId, paper.approvalRequestId());
    }

    /** College or School Admin of this institution (active role), who also holds the student leave right. */
    public boolean isInstitutionAdmin(UUID tenantId, UUID userId, UUID institutionId) {
        String role = TenantContext.isSet() ? TenantContext.currentActiveRoleCode() : null;
        if (institutionId == null || !("COLLEGE_ADMIN".equals(role) || "SCHOOL_ADMIN".equals(role))) return false;
        RbacPrincipal caller = new RbacPrincipal(tenantId, userId);
        return permissions.can(caller, VIEW_ACTION, permissions.targetScope(caller, institutionId, null),
                RbacTarget.NONE).allowed();
    }

    /** Someone who already decided a step, or who may decide the step the leave is waiting at now. */
    private boolean isApprover(UUID tenantId, UUID userId, UUID approvalRequestId) {
        if (approvalRequestId == null) return false;
        ApprovalRequest request = approvalRequests
                .findByIdTenantIdAndIdApprovalRequestId(tenantId, approvalRequestId).orElse(null);
        if (request == null) return false;
        List<ApprovalStep> steps = approvalSteps
                .findByIdTenantIdAndApprovalRequestIdOrderByStepNoAsc(tenantId, approvalRequestId);
        for (ApprovalStep step : steps) {
            if (userId.equals(step.getActedByUserId()) && !"SKIPPED".equals(step.getDecision())) return true;
        }
        return "PENDING".equals(request.getStatus()) && steps.stream()
                .filter(step -> step.getStepNo() == request.getCurrentStepNo())
                .anyMatch(step -> approvals.mayDecideStep(tenantId, userId, request, step));
    }
}
