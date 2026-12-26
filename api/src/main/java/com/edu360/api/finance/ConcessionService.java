package com.edu360.api.finance;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepId;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ConcessionService {
    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final ApprovalRequestRepository approvalRequests;
    private final ApprovalStepRepository approvalSteps;
    private final AuditLogService audit;

    private com.edu360.api.approval.StandaloneSchoolApprovals standaloneApprovals;

    private com.edu360.api.approval.StandaloneCollegeApprovals collegeApprovals;

    /** Standalone-college approval ladder (decision TPA-16). Optional so existing callers and tests are unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setStandaloneCollegeApprovals(com.edu360.api.approval.StandaloneCollegeApprovals approvals) {
        this.collegeApprovals = approvals;
    }

    /** Standalone school ladder, else standalone college ladder, else null (the existing path for every other tenant). */
    private java.util.List<String> ladderStepRoles(UUID tenantId, UUID institutionId,
            com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind kind, String requesterRole) {
        java.util.List<String> roles = standaloneApprovals == null ? null
                : standaloneApprovals.stepRoles(tenantId, institutionId, kind, requesterRole);
        if (roles == null && collegeApprovals != null) {
            roles = collegeApprovals.stepRoles(tenantId, institutionId, kind, requesterRole);
        }
        return roles;
    }

    private void insertLadderSteps(UUID tenantId, UUID approvalRequestId, java.util.List<String> roles, UUID actor,
            java.time.OffsetDateTime now) {
        if (standaloneApprovals != null) {
            standaloneApprovals.insertSteps(tenantId, approvalRequestId, roles, actor, now);
        } else {
            collegeApprovals.insertSteps(tenantId, approvalRequestId, roles, actor, now);
        }
    }

    /** Standalone-school approval chain (decision TPA-16). Optional so existing callers and tests are unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setStandaloneSchoolApprovals(com.edu360.api.approval.StandaloneSchoolApprovals approvals) {
        this.standaloneApprovals = approvals;
    }

    @Transactional
    public Map<String, Object> request(UUID tenantId, TenantPrincipal actor, ConcessionRequest request) {
        Map<String, Object> target = jdbc.query("""
            SELECT si.institution_id, si.student_installment_id, si.status AS installment_status,
                   nd.net_due, fs.fee_structure_id
              FROM app.student_fee_account sfa
              JOIN app.student_installment si
                ON si.tenant_id=sfa.tenant_id
               AND si.student_fee_account_id=sfa.student_fee_account_id
              JOIN app.fee_assignment fa
                ON fa.tenant_id=si.tenant_id AND fa.fee_assignment_id=si.fee_assignment_id
              JOIN app.fee_structure fs
                ON fs.tenant_id=fa.tenant_id AND fs.fee_structure_id=fa.fee_structure_id
              JOIN app.v_installment_net_due nd
                ON nd.tenant_id=si.tenant_id AND nd.student_installment_id=si.student_installment_id
             WHERE sfa.tenant_id=:tenantId
               AND sfa.student_fee_account_id=:accountId
               AND si.student_installment_id=:installmentId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("accountId", request.studentFeeAccountId())
                    .addValue("installmentId", request.studentInstallmentId()), rs -> {
                if (!rs.next()) return null;
                return Map.of("institutionId", rs.getObject("institution_id", UUID.class),
                        "installmentStatus", rs.getString("installment_status"),
                        "netDue", rs.getBigDecimal("net_due"),
                        "feeStructureId", rs.getObject("fee_structure_id", UUID.class));
            });
        if (target == null) throw new ResourceNotFoundException("Student installment not found for the fee account.");

        UUID institutionId = (UUID) target.get("institutionId");
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()),
                "CONCESSION_REQUEST", RbacScope.institution(institutionId), RbacTarget.NONE);

        if (!"UNPAID".equals(target.get("installmentStatus"))) {
            throw new BusinessRuleViolationException("CONCESSION_INSTALLMENT_NOT_OPEN",
                    "A concession can only be requested against an unpaid installment.");
        }
        BigDecimal netDue = (BigDecimal) target.get("netDue");
        if (request.amount().compareTo(netDue) > 0) {
            throw new BusinessRuleViolationException("CONCESSION_EXCEEDS_OUTSTANDING",
                    "The concession cannot exceed the installment's current net due.");
        }
        Integer matchingHead = jdbc.queryForObject("""
            SELECT COUNT(*) FROM app.fee_structure_line
             WHERE tenant_id=:tenantId AND fee_structure_id=:feeStructureId AND fee_head_id=:feeHeadId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("feeStructureId", target.get("feeStructureId"))
                    .addValue("feeHeadId", request.feeHeadId()), Integer.class);
        if (matchingHead == null || matchingHead == 0) {
            throw new BusinessRuleViolationException("CONCESSION_FEE_HEAD_MISMATCH",
                    "The selected fee head is not part of the installment's fee structure.");
        }

        UUID concessionId = UUID.randomUUID();
        UUID approvalRequestId = UUID.randomUUID();
        Instant now = Instant.now();
        String activeRole = TenantContext.currentActiveRoleCode();
        if (activeRole == null || activeRole.isBlank()) {
            throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED",
                    "Select the active Accountant role before requesting a concession.");
        }

        ApprovalRequest approval = ApprovalRequest.builder()
                .id(new ApprovalRequestId(tenantId, approvalRequestId))
                .institutionId(institutionId)
                .processCode("CONCESSION")
                .subjectType("CONCESSION")
                .subjectId(concessionId)
                .requestedByUserId(actor.userAccountId())
                .requesterActiveRole(activeRole)
                .status("PENDING")
                .currentStepNo((short) 1)
                .createdAt(now).createdBy(actor.userAccountId())
                .updatedAt(now).updatedBy(actor.userAccountId())
                .rowVersion(1)
                .build();
        approvalRequests.saveAndFlush(approval);

        jdbc.update("""
            INSERT INTO app.concession
              (tenant_id, concession_id, institution_id, student_fee_account_id,
               student_installment_id, fee_head_id, amount, reason, requested_by,
               approval_request_id, status, created_by, updated_by)
            VALUES
              (:tenantId, :concessionId, :institutionId, :accountId,
               :installmentId, :feeHeadId, :amount, :reason, :actorId,
               :approvalRequestId, 'REQUESTED', :actorId, :actorId)
            """, new MapSqlParameterSource()
                .addValue("tenantId", tenantId).addValue("concessionId", concessionId)
                .addValue("institutionId", institutionId).addValue("accountId", request.studentFeeAccountId())
                .addValue("installmentId", request.studentInstallmentId()).addValue("feeHeadId", request.feeHeadId())
                .addValue("amount", request.amount()).addValue("reason", request.reason())
                .addValue("actorId", actor.userAccountId()).addValue("approvalRequestId", approvalRequestId));

        java.util.List<String> standaloneRoles = ladderStepRoles(tenantId, institutionId,
                        com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind.MONEY, activeRole);
        String approverRole;
        if (standaloneRoles != null) {
            // Standalone school (TPA-16): Principal, then Management. Replaces PO-T04 Management-first.
            approverRole = standaloneRoles.get(0);
            insertLadderSteps(tenantId, approvalRequestId, standaloneRoles, actor.userAccountId(),
                    java.time.OffsetDateTime.ofInstant(now, java.time.ZoneOffset.UTC));
        } else {
        // Management is first; Trustees (Governing Body Approver) act when no Management
        // assignment exists. If neither is assigned, the MANAGEMENT step rolls down to the
        // Principal by default or a designated Finance Director via the existing override.
        approverRole = jdbc.query("""
            SELECT rd.role_code
              FROM app.user_role_assignment ura
              JOIN app.role_definition rd
                ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
             WHERE ura.tenant_id=:tenantId
               AND ura.scope_type='TENANT'
               AND ura.status='ACTIVE'
               AND rd.status='ACTIVE'
               AND rd.role_code IN ('MANAGEMENT','GOVERNING_BODY_APPROVER')
               AND (ura.effective_from IS NULL OR ura.effective_from <= now())
               AND (ura.effective_to IS NULL OR ura.effective_to > now())
             ORDER BY CASE rd.role_code WHEN 'MANAGEMENT' THEN 1 ELSE 2 END
             LIMIT 1
            """, Map.of("tenantId", tenantId), rs -> rs.next() ? rs.getString(1) : null);
        if (approverRole == null) approverRole = "MANAGEMENT";

        ApprovalStep step = ApprovalStep.builder()
                .id(new ApprovalStepId(tenantId, UUID.randomUUID()))
                .approvalRequestId(approvalRequestId)
                .stepNo((short) 1)
                .approverRoleCode(approverRole)
                .decision("PENDING")
                .createdAt(now).createdBy(actor.userAccountId())
                .updatedAt(now).updatedBy(actor.userAccountId())
                .rowVersion(1)
                .build();
        approvalSteps.save(step);
        }

        audit.record(AuditEventType.CREATE, null, actor.userAccountId().toString(),
                tenantId.toString(), "Fee concession " + concessionId + " submitted for PO-T04 approval.");
        return Map.of("concessionId", concessionId, "approvalRequestId", approvalRequestId,
                "status", "REQUESTED", "approverRole", approverRole,
                "approvalChain", standaloneRoles != null
                        ? com.edu360.api.approval.StandaloneSchoolApprovals.chainWords(standaloneRoles)
                        : approverRole);
    }

    public record ConcessionRequest(UUID studentFeeAccountId, UUID studentInstallmentId,
            UUID feeHeadId, BigDecimal amount, String reason) {
        public ConcessionRequest {
            if (studentFeeAccountId == null || studentInstallmentId == null || feeHeadId == null) {
                throw new IllegalArgumentException("Fee account, installment and fee head are required.");
            }
            if (amount == null || amount.signum() <= 0) {
                throw new IllegalArgumentException("Concession amount must be positive.");
            }
            if (reason == null || reason.isBlank() || reason.length() > 1000) {
                throw new IllegalArgumentException("Concession reason must contain 1–1000 characters.");
            }
        }
    }
}
