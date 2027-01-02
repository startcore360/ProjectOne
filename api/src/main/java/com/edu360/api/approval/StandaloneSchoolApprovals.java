package com.edu360.api.approval;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.edu360.api.approval.StandaloneSchoolApprovalChain.Holders;
import com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.tenant.StandaloneSchoolPolicy;

/**
 * WHAT: the bridge between the pure standalone-school approval matrix ({@link StandaloneSchoolApprovalChain})
 * and the services that raise approval requests (payroll, fees, records, notices).
 *
 * HOW: a service asks {@link #stepRoles}. It gets {@code null} when the tenant is not a standalone school (the
 * service then runs its existing code, unchanged), or the ordered approver roles for this request. The service
 * writes the request itself as before and calls {@link #insertSteps} instead of inserting its single step.
 *
 * WHY: colleges, universities and university-group schools must keep exactly today's approvers (decision TPA-16),
 * so every new rule is behind {@code null}-means-legacy and nothing else changes for them.
 */
@Component
public class StandaloneSchoolApprovals {

    private final StandaloneSchoolPolicy policy;
    private final ApprovalRouting routing;
    private JdbcTemplate jdbc;
    private ApprovalNotifier notifier;

    public StandaloneSchoolApprovals(StandaloneSchoolPolicy policy, ApprovalRouting routing) {
        this.policy = policy;
        this.routing = routing;
    }

    @Autowired(required = false)
    public void setDataSource(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @Autowired(required = false)
    public void setApprovalNotifier(ApprovalNotifier notifier) {
        this.notifier = notifier;
    }

    public boolean isStandaloneSchool(UUID tenantId) {
        return policy.isStandaloneSchool(tenantId);
    }

    /**
     * The approver roles for this request, or {@code null} when the tenant is not a standalone school.
     * A standalone school with nobody who can approve gets a clear business error (nothing is created).
     */
    public List<String> stepRoles(UUID tenantId, UUID institutionId, Kind kind, String requesterRole) {
        if (!policy.isStandaloneSchool(tenantId)) {
            return null;
        }
        Holders holders = new Holders(
                routing.anyHolder(tenantId, StandaloneSchoolApprovalChain.PRINCIPAL, institutionId),
                routing.anyHolder(tenantId, StandaloneSchoolApprovalChain.VICE_PRINCIPAL, institutionId),
                routing.anyHolder(tenantId, StandaloneSchoolApprovalChain.MANAGEMENT, institutionId),
                routing.anyHolder(tenantId, StandaloneSchoolApprovalChain.GOVERNING_BODY, institutionId));
        List<String> roles = StandaloneSchoolApprovalChain.steps(kind, requesterRole, holders);
        if (roles.isEmpty()) {
            throw new BusinessRuleViolationException("NO_APPROVER_AVAILABLE",
                    "Nobody is set up to approve this yet. Add a Principal or Management person under Staff, then try again.");
        }
        return roles;
    }

    /** Plain-words role name for messages, e.g. SCHOOL_PRINCIPAL becomes "the Principal". */
    public static String roleWords(String role) {
        return switch (role == null ? "" : role) {
            case StandaloneSchoolApprovalChain.PRINCIPAL -> "the Principal";
            case StandaloneSchoolApprovalChain.VICE_PRINCIPAL -> "the Vice Principal";
            case StandaloneSchoolApprovalChain.MANAGEMENT -> "Management";
            case StandaloneSchoolApprovalChain.GOVERNING_BODY -> "the Governing Body Approver";
            // Standalone-college posts (StandaloneCollegeApprovalChain); schools never produce these codes.
            case StandaloneCollegeApprovalChain.PRINCIPAL -> "the Principal";
            case StandaloneCollegeApprovalChain.VICE_PRINCIPAL -> "the Vice Principal";
            case StandaloneCollegeApprovalChain.HR_MANAGER -> "the HR Manager";
            default -> role == null ? "an approver" : role.toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
        };
    }

    /** "the Principal, then Management" - who approves, in order, for a message to the person who submitted. */
    public static String chainWords(List<String> roles) {
        return String.join(", then ", roles.stream().map(StandaloneSchoolApprovals::roleWords).toList());
    }

    /**
     * Writes one pending step per approver role, in order (step 1 first). Tenant-type neutral: the standalone
     * college facade ({@link StandaloneCollegeApprovals}) writes its steps through here too.
     */
    public void insertSteps(UUID tenantId, UUID approvalRequestId, List<String> roles, UUID actor, OffsetDateTime now) {
        short stepNo = 1;
        for (String role : roles) {
            jdbc.update("""
                    INSERT INTO app.approval_step
                      (tenant_id,approval_step_id,approval_request_id,step_no,approver_role_code,decision,
                       created_at,created_by,updated_at,updated_by,row_version)
                    VALUES (?,?,?,?,?,?,?,?,?,?,1)
                    """, tenantId, UUID.randomUUID(), approvalRequestId, stepNo++, role, "PENDING",
                    now, actor, now, actor);
        }
        notifyFirstApprover(tenantId, approvalRequestId, roles.get(0), actor);
    }

    /** Best effort: tells the first approver. A failure here never undoes the request. */
    private void notifyFirstApprover(UUID tenantId, UUID approvalRequestId, String role, UUID requester) {
        if (notifier == null) return;
        try {
            jdbc.query("SELECT institution_id, process_code FROM app.approval_request WHERE tenant_id=? AND approval_request_id=?",
                    rs -> {
                        notifier.notifyApprovers(tenantId, rs.getObject(1, UUID.class), role, approvalRequestId,
                                rs.getString(2), 1, requester);
                    }, tenantId, approvalRequestId);
        } catch (RuntimeException ignored) {
            // notifications are best effort
        }
    }
}
