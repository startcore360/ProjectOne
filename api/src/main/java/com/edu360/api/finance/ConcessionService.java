package com.edu360.api.finance;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.ApprovalStep;
import com.edu360.api.approval.ApprovalStepId;
import com.edu360.api.approval.ApprovalStepRepository;
import com.edu360.api.audit.AuditEntry;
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
            SELECT si.institution_id, fs.fee_structure_id
              FROM app.student_fee_account sfa
              JOIN app.student_installment si
                ON si.tenant_id=sfa.tenant_id
               AND si.student_fee_account_id=sfa.student_fee_account_id
              JOIN app.fee_assignment fa
                ON fa.tenant_id=si.tenant_id AND fa.fee_assignment_id=si.fee_assignment_id
              JOIN app.fee_structure fs
                ON fs.tenant_id=fa.tenant_id AND fs.fee_structure_id=fa.fee_structure_id
             WHERE sfa.tenant_id=:tenantId
               AND sfa.student_fee_account_id=:accountId
               AND si.student_installment_id=:installmentId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("accountId", request.studentFeeAccountId())
                    .addValue("installmentId", request.studentInstallmentId()), rs -> {
                if (!rs.next()) return null;
                return Map.of("institutionId", rs.getObject("institution_id", UUID.class),
                        "feeStructureId", rs.getObject("fee_structure_id", UUID.class));
            });
        if (target == null) throw new ResourceNotFoundException("This instalment was not found on the student's fee account.");

        UUID institutionId = (UUID) target.get("institutionId");
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()),
                "CONCESSION_REQUEST", RbacScope.institution(institutionId), RbacTarget.NONE);

        // Lock first, read after: two requests for one instalment run one after the other, and each sees the other.
        jdbc.query("""
            SELECT 1 FROM app.student_installment
             WHERE tenant_id=:tenantId AND student_installment_id=:installmentId FOR UPDATE
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("installmentId", request.studentInstallmentId()), rs -> null);
        Room room = room(tenantId, request.studentInstallmentId());
        if (!"UNPAID".equals(room.status())) {
            throw new BusinessRuleViolationException("CONCESSION_INSTALLMENT_NOT_OPEN",
                    "This instalment is already paid or cancelled, so a discount cannot be asked for.");
        }
        if (request.amount().stripTrailingZeros().scale() > 2) {
            throw new BusinessRuleViolationException("CONCESSION_AMOUNT_INVALID",
                    "Enter the discount in rupees and paise, with at most 2 digits after the point.");
        }
        if (request.amount().compareTo(room.available()) > 0) {
            throw new BusinessRuleViolationException("CONCESSION_EXCEEDS_OUTSTANDING", room.waiting().signum() == 0
                    ? "The discount is more than what is still to pay on this instalment (" + FeeReceiptPdf.rupees(room.netDue()) + ")."
                    : "Discounts of " + FeeReceiptPdf.rupees(room.waiting()) + " are already waiting for approval on this instalment. "
                            + "You can ask for at most " + FeeReceiptPdf.rupees(room.available()) + " more.");
        }
        Integer matchingHead = jdbc.queryForObject("""
            SELECT COUNT(*) FROM app.fee_structure_line
             WHERE tenant_id=:tenantId AND fee_structure_id=:feeStructureId AND fee_head_id=:feeHeadId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("feeStructureId", target.get("feeStructureId"))
                    .addValue("feeHeadId", request.feeHeadId()), Integer.class);
        if (matchingHead == null || matchingHead == 0) {
            throw new BusinessRuleViolationException("CONCESSION_FEE_HEAD_MISMATCH",
                    "This fee item is not part of the student's fees. Choose another fee item.");
        }

        UUID concessionId = UUID.randomUUID();
        UUID approvalRequestId = UUID.randomUUID();
        Instant now = Instant.now();
        String activeRole = TenantContext.currentActiveRoleCode();
        if (activeRole == null || activeRole.isBlank()) {
            throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED",
                    "Choose your role first, then ask for the discount.");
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
                .addValue("amount", request.amount()).addValue("reason", request.reason().trim())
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

        // The structured entry carries the institution of the instalment and the active role of the person.
        audit.record(new AuditEntry(AuditEventType.CREATE, "CONCESSION_REQUEST", "CONCESSION", concessionId, institutionId,
                null, Map.of("status", "REQUESTED", "amount", request.amount(),
                        "student_installment_id", request.studentInstallmentId().toString(),
                        "fee_head_id", request.feeHeadId().toString(),
                        "approval_request_id", approvalRequestId.toString()), 1, "F", "SUCCESS"));
        return Map.of("concessionId", concessionId, "approvalRequestId", approvalRequestId,
                "status", "REQUESTED", "approverRole", approverRole,
                "approvalChain", standaloneRoles != null
                        ? com.edu360.api.approval.StandaloneSchoolApprovals.chainWords(standaloneRoles)
                        : approverRole);
    }

    /** How much discount an instalment can still take. Requests that wait for approval are counted as used. */
    private Room room(UUID tenantId, UUID installmentId) {
        return jdbc.queryForObject("""
            SELECT nd.status, GREATEST(nd.net_due, 0) AS net_due,
                   COALESCE((SELECT SUM(c.amount) FROM app.concession c
                              WHERE c.tenant_id=nd.tenant_id AND c.student_installment_id=nd.student_installment_id
                                AND c.status='REQUESTED'), 0) AS waiting,
                   app.is_period_locked(nd.tenant_id, nd.institution_id, CURRENT_DATE) AS month_locked
              FROM app.v_installment_net_due nd
             WHERE nd.tenant_id=:tenantId AND nd.student_installment_id=:installmentId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("installmentId", installmentId),
                (rs, row) -> new Room(rs.getString("status"), rs.getBigDecimal("net_due"), rs.getBigDecimal("waiting"),
                        rs.getBoolean("month_locked")));
    }

    private record Room(String status, BigDecimal netDue, BigDecimal waiting, boolean monthLocked) {
        BigDecimal available() { return netDue.subtract(waiting).max(BigDecimal.ZERO); }
    }

    /** What the discount form needs for one instalment: the fee items that may be chosen and the largest amount. */
    @Transactional(readOnly = true)
    public Map<String, Object> options(UUID tenantId, TenantPrincipal actor, UUID installmentId) {
        Map<String, Object> target = jdbc.query("""
            SELECT si.institution_id, fa.fee_structure_id
              FROM app.student_installment si
              JOIN app.fee_assignment fa ON fa.tenant_id=si.tenant_id AND fa.fee_assignment_id=si.fee_assignment_id
             WHERE si.tenant_id=:tenantId AND si.student_installment_id=:installmentId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("installmentId", installmentId),
                rs -> rs.next() ? Map.of("institutionId", rs.getObject(1, UUID.class),
                        "feeStructureId", rs.getObject(2, UUID.class)) : null);
        if (target == null) throw new ResourceNotFoundException("This instalment was not found.");
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), "CONCESSION_REQUEST",
                RbacScope.institution((UUID) target.get("institutionId")), RbacTarget.NONE);
        Room room = room(tenantId, installmentId);
        // A library fine or bus charge has its own instalment. Its item can be chosen only when it is in the structure,
        // the same rule as when the request is saved.
        return Map.of("status", room.status(), "netDue", room.netDue(), "waitingAmount", room.waiting(),
                "availableAmount", room.available(), "monthLocked", room.monthLocked(),
                "feeItems", jdbc.queryForList("""
            SELECT fh.fee_head_id AS "feeHeadId", fh.fee_head_name AS "name"
              FROM app.fee_structure_line l
              JOIN app.fee_head fh ON fh.tenant_id=l.tenant_id AND fh.fee_head_id=l.fee_head_id
             WHERE l.tenant_id=:tenantId AND l.fee_structure_id=:structureId
             GROUP BY fh.fee_head_id, fh.fee_head_name
             ORDER BY fh.fee_head_name
            """, Map.of("tenantId", tenantId, "structureId", target.get("feeStructureId"))));
    }

    /**
     * Discount requests of one institution, newest first: for the people who ask and the people who approve.
     * The approver is the person who decided, or the post that has to decide next.
     */
    @Transactional(readOnly = true)
    public java.util.List<Map<String, Object>> list(UUID tenantId, TenantPrincipal actor, UUID institutionId,
            String status, String q, UUID accountId) {
        FeeAccountAccess.authorizeAny(permissions, new RbacPrincipal(tenantId, actor.userAccountId()),
                RbacScope.institution(institutionId), "CONCESSION_REQUEST", "CONCESSION_APPROVE");
        if (status != null && !java.util.Set.of("REQUESTED", "APPLIED", "REJECTED").contains(status)) {
            throw new IllegalArgumentException("Choose waiting, approved or rejected requests.");
        }
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("tenantId", tenantId)
                .addValue("institutionId", institutionId).addValue("term", FeeReadService.likeTerm(q));
        String filter = "";
        if (status != null) {
            filter += " AND c.status=:status";
            params.addValue("status", status);
        }
        if (accountId != null) {
            filter += " AND c.student_fee_account_id=:accountId";
            params.addValue("accountId", accountId);
        }
        return jdbc.queryForList("""
            SELECT c.concession_id AS "concessionId", c.created_at AS "requestedAt", c.amount, c.reason,
                   CASE WHEN ar.status='CANCELLED' THEN 'CANCELLED' ELSE c.status END AS status,
                   c.student_fee_account_id AS "studentFeeAccountId", c.student_installment_id AS "studentInstallmentId",
                   sp.full_name AS "studentName", sp.student_code AS "studentCode",
                   si.installment_no AS "installmentNumber", si.due_date AS "dueDate", si.status AS "installmentStatus",
                   fh.fee_head_name AS "feeItemName", asked.display_name AS "requestedByName",
                   next_role.role_name AS "waitingFor", decider.display_name AS "decidedByName",
                   last_step.decided_at AS "decidedAt",
                   CASE WHEN last_step.decision='REJECTED' THEN last_step.remark END AS "rejectReason"
              FROM app.concession c
              JOIN app.student_fee_account sfa
                ON sfa.tenant_id=c.tenant_id AND sfa.student_fee_account_id=c.student_fee_account_id
              JOIN app.student_profile sp ON sp.tenant_id=sfa.tenant_id AND sp.student_profile_id=sfa.student_profile_id
              LEFT JOIN app.student_installment si
                ON si.tenant_id=c.tenant_id AND si.student_installment_id=c.student_installment_id
              LEFT JOIN app.fee_head fh ON fh.tenant_id=c.tenant_id AND fh.fee_head_id=c.fee_head_id
              LEFT JOIN app.user_account asked ON asked.tenant_id=c.tenant_id AND asked.user_account_id=c.requested_by
              LEFT JOIN app.approval_request ar
                ON ar.tenant_id=c.tenant_id AND ar.approval_request_id=c.approval_request_id
              LEFT JOIN LATERAL (SELECT s.approver_role_code FROM app.approval_step s
                                  WHERE s.tenant_id=c.tenant_id AND s.approval_request_id=c.approval_request_id
                                    AND s.decision='PENDING' ORDER BY s.step_no LIMIT 1) next_step ON c.status='REQUESTED'
              LEFT JOIN LATERAL (SELECT rd.role_name FROM app.role_definition rd
                                  WHERE rd.tenant_id=c.tenant_id AND rd.role_code=next_step.approver_role_code
                                  ORDER BY (rd.status='ACTIVE') DESC LIMIT 1) next_role ON true
              LEFT JOIN LATERAL (SELECT s.acted_by_user_id, s.decided_at, s.remark, s.decision FROM app.approval_step s
                                  WHERE s.tenant_id=c.tenant_id AND s.approval_request_id=c.approval_request_id
                                    AND s.decision IN ('APPROVED','REJECTED')
                                  ORDER BY s.step_no DESC LIMIT 1) last_step ON true
              LEFT JOIN app.user_account decider
                ON decider.tenant_id=c.tenant_id AND decider.user_account_id=last_step.acted_by_user_id
             WHERE c.tenant_id=:tenantId AND c.institution_id=:institutionId
               AND (sp.full_name ILIKE :term OR sp.student_code ILIKE :term OR sp.admission_id ILIKE :term)
            """ + filter + " ORDER BY c.created_at DESC, c.concession_id LIMIT 200", params);
    }

    public record ConcessionRequest(UUID studentFeeAccountId, UUID studentInstallmentId,
            UUID feeHeadId, BigDecimal amount, String reason) {
        public ConcessionRequest {
            if (studentFeeAccountId == null || studentInstallmentId == null || feeHeadId == null) {
                throw new IllegalArgumentException("Choose the instalment and the fee item.");
            }
            if (amount == null || amount.signum() <= 0) {
                throw new IllegalArgumentException("The discount must be more than zero.");
            }
            if (reason == null || reason.isBlank() || reason.length() > 1000) {
                throw new IllegalArgumentException("Write the reason, in at most 1000 letters.");
            }
        }
    }
}
