package com.edu360.api.approval;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.edu360.api.approval.StandaloneSchoolApprovalChain.Holders;
import com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.tenant.StandaloneCollegePolicy;

/**
 * WHAT: the bridge between the pure standalone-college ladder ({@link StandaloneCollegeApprovalChain}) and the
 * services that raise approval requests. The college twin of {@link StandaloneSchoolApprovals}.
 *
 * HOW: same contract as the school facade - {@code null} when the tenant is not a standalone college (the
 * service runs its existing code, unchanged), otherwise the ordered approver roles. A standalone college with
 * nobody who can approve gets NO_APPROVER_AVAILABLE and nothing is created. Steps are written by the shared
 * {@link StandaloneSchoolApprovals#insertSteps} writer, which is tenant-type neutral.
 *
 * WHY: schools, universities and university-group colleges must keep exactly today's approvers (TPA-16).
 */
@Component
public class StandaloneCollegeApprovals {

    private final StandaloneCollegePolicy policy;
    private final ApprovalRouting routing;
    private final StandaloneSchoolApprovals stepWriter;

    public StandaloneCollegeApprovals(StandaloneCollegePolicy policy, ApprovalRouting routing,
            StandaloneSchoolApprovals stepWriter) {
        this.policy = policy;
        this.routing = routing;
        this.stepWriter = stepWriter;
    }

    public boolean isStandaloneCollege(UUID tenantId) {
        return policy.isStandaloneCollege(tenantId);
    }

    /** The approver roles for this request, or {@code null} when the tenant is not a standalone college. */
    public List<String> stepRoles(UUID tenantId, UUID institutionId, Kind kind, String requesterRole) {
        if (!policy.isStandaloneCollege(tenantId)) {
            return null;
        }
        return requireSome(StandaloneCollegeApprovalChain.steps(kind, requesterRole, holders(tenantId, institutionId)));
    }

    /** Exam timetable: Vice Principal (College) first; {@code null} when not a standalone college. */
    public List<String> examTimetableStepRoles(UUID tenantId, UUID institutionId, String requesterRole) {
        if (!policy.isStandaloneCollege(tenantId)) {
            return null;
        }
        return requireSome(StandaloneCollegeApprovalChain.examTimetableSteps(requesterRole,
                holders(tenantId, institutionId)));
    }

    /**
     * Payroll run, payroll unlock and salary change: the HR Manager verifies first (when one is active and is not
     * the requester), then the MONEY chain. {@code null} when not a standalone college.
     */
    public List<String> hrThenMoneyStepRoles(UUID tenantId, UUID institutionId, String requesterRole) {
        List<String> money = stepRoles(tenantId, institutionId, Kind.MONEY, requesterRole);
        if (money == null) {
            return null;
        }
        boolean hr = routing.anyHolder(tenantId, StandaloneCollegeApprovalChain.HR_MANAGER, institutionId);
        return StandaloneCollegeApprovalChain.withHrVerify(money, requesterRole, hr);
    }

    /** Writes one pending step per approver role, in order, and tells the first approver. */
    public void insertSteps(UUID tenantId, UUID approvalRequestId, List<String> roles, UUID actor, OffsetDateTime now) {
        stepWriter.insertSteps(tenantId, approvalRequestId, roles, actor, now);
    }

    private Holders holders(UUID tenantId, UUID institutionId) {
        return new Holders(
                routing.anyHolder(tenantId, StandaloneCollegeApprovalChain.PRINCIPAL, institutionId),
                routing.anyHolder(tenantId, StandaloneCollegeApprovalChain.VICE_PRINCIPAL, institutionId),
                routing.anyHolder(tenantId, StandaloneCollegeApprovalChain.MANAGEMENT, institutionId),
                routing.anyHolder(tenantId, StandaloneCollegeApprovalChain.GOVERNING_BODY, institutionId));
    }

    private static List<String> requireSome(List<String> roles) {
        if (roles.isEmpty()) {
            throw new BusinessRuleViolationException("NO_APPROVER_AVAILABLE",
                    "Nobody is set up to approve this yet. Add a Principal or Management person under Staff, then try again.");
        }
        return roles;
    }
}
