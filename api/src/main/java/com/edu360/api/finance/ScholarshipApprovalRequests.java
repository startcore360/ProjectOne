package com.edu360.api.finance;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepId;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.approval.StandaloneCollegeApprovals;
import com.edu360.api.approval.StandaloneSchoolApprovalChain;
import com.edu360.api.approval.StandaloneSchoolApprovals;
import com.edu360.api.exception.BusinessRuleViolationException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Raises the approval request of a scholarship list, with the same approvers as a fee discount
 * ({@link ConcessionService}): the MONEY ladder in a standalone school or college (TPA-16), otherwise Management, or
 * the Governing Body Approver when there is no Management, with roll-down (PO-T04).
 */
@Component
@RequiredArgsConstructor
class ScholarshipApprovalRequests {
    static final String PROCESS = "SCHOLARSHIP_LIST";
    static final String SUBJECT = "SCHOLARSHIP_AWARD_LIST";
    private final NamedParameterJdbcTemplate jdbc;
    private final ApprovalRequestRepository requests;
    private final ApprovalStepRepository steps;
    private final StandaloneSchoolApprovals schoolApprovals;
    private final StandaloneCollegeApprovals collegeApprovals;

    /** {@code approvers} is for people, for example "the Principal, then Management". */
    record Raised(UUID approvalRequestId, String approvers) {}

    Raised raise(UUID tenantId, UUID institutionId, UUID listId, UUID actor, String activeRole) {
        if (activeRole == null || activeRole.isBlank()) {
            throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED",
                    "Choose the role you are working in, then send the list again.");
        }
        List<String> ladder = schoolApprovals.stepRoles(tenantId, institutionId,
                StandaloneSchoolApprovalChain.Kind.MONEY, activeRole);
        if (ladder == null) {
            ladder = collegeApprovals.stepRoles(tenantId, institutionId, StandaloneSchoolApprovalChain.Kind.MONEY, activeRole);
        }
        Instant now = Instant.now();
        UUID requestId = UUID.randomUUID();
        requests.saveAndFlush(ApprovalRequest.builder().id(new ApprovalRequestId(tenantId, requestId))
                .institutionId(institutionId).processCode(PROCESS).subjectType(SUBJECT).subjectId(listId)
                .requestedByUserId(actor).requesterActiveRole(activeRole).status("PENDING").currentStepNo((short) 1)
                .createdAt(now).createdBy(actor).updatedAt(now).updatedBy(actor).rowVersion(1).build());
        if (ladder != null) {
            schoolApprovals.insertSteps(tenantId, requestId, ladder, actor, OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
            return new Raised(requestId, StandaloneSchoolApprovals.chainWords(ladder));
        }
        String role = firstApprover(tenantId);
        steps.saveAndFlush(ApprovalStep.builder().id(new ApprovalStepId(tenantId, UUID.randomUUID()))
                .approvalRequestId(requestId).stepNo((short) 1).approverRoleCode(role).decision("PENDING")
                .createdAt(now).createdBy(actor).updatedAt(now).updatedBy(actor).rowVersion(1).build());
        return new Raised(requestId, StandaloneSchoolApprovals.roleWords(role));
    }

    private String firstApprover(UUID tenantId) {
        String role = jdbc.query("""
            SELECT rd.role_code
              FROM app.user_role_assignment ura
              JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
             WHERE ura.tenant_id=:tenantId AND ura.scope_type='TENANT' AND ura.status='ACTIVE' AND rd.status='ACTIVE'
               AND rd.role_code IN ('MANAGEMENT','GOVERNING_BODY_APPROVER')
               AND (ura.effective_from IS NULL OR ura.effective_from <= now())
               AND (ura.effective_to IS NULL OR ura.effective_to > now())
             ORDER BY CASE rd.role_code WHEN 'MANAGEMENT' THEN 1 ELSE 2 END
             LIMIT 1
            """, Map.of("tenantId", tenantId), rs -> rs.next() ? rs.getString(1) : null);
        // With neither, the Management step rolls down to the Principal or a chosen Finance Director.
        return role == null ? StandaloneSchoolApprovalChain.MANAGEMENT : role;
    }
}
