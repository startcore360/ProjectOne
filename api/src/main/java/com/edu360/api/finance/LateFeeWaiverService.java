package com.edu360.api.finance;

import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.approval.ApprovalRequestId;
import com.edu360.api.approval.ApprovalRequestRepository;
import com.edu360.api.approval.StandaloneCollegeApprovals;
import com.edu360.api.approval.StandaloneSchoolApprovalChain.Kind;
import com.edu360.api.approval.StandaloneSchoolApprovals;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Asks to waive the late fee of one instalment (LATE_FEE_WAIVER_REQUEST, UD-60).
 * One request covers every fine entry on the instalment that is not waived yet, as one approval. A fine that is added
 * while the request waits is not part of it. The approval chain is the one of a fee concession (PO-T04, TPA-16).
 */
@Service
@RequiredArgsConstructor
public class LateFeeWaiverService {
    static final String PROCESS = "LATE_FEE_WAIVER";
    static final String REQUEST_ACTION = "LATE_FEE_WAIVER_REQUEST";
    private static final int LIST_LIMIT = 500;

    private final NamedParameterJdbcTemplate jdbc;
    private final LateFeeAccess access;
    private final ApprovalRequestRepository approvalRequests;
    private final StandaloneSchoolApprovals schoolApprovals;
    private final StandaloneCollegeApprovals collegeApprovals;
    private final AuditLogService audit;

    public record WaiverInput(UUID studentInstallmentId, String reason) { }

    /** Unpaid instalments that carry a late fee, oldest due first. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listFines(UUID tenantId, TenantPrincipal actor, UUID institutionId, String q) {
        access.requireRead(tenantId, actor, institutionId);
        return jdbc.queryForList("""
            SELECT v.student_installment_id AS "studentInstallmentId", v.student_fee_account_id AS "studentFeeAccountId",
                   sp.full_name AS "studentName", sp.student_code AS "studentCode",
                   v.installment_no AS "installmentNumber", v.due_date AS "dueDate",
                   v.late_fee_amount AS "chargedAmount", v.late_fee_waiver_amount AS "waivedAmount",
                   v.late_fee_amount - v.late_fee_waiver_amount AS "fineAmount",
                   v.outstanding_amount AS "outstandingAmount", waiting.amount AS "waitingAmount"
              FROM app.v_fee_invoice v
              JOIN app.student_profile sp ON sp.tenant_id=v.tenant_id AND sp.student_profile_id=v.student_profile_id
              LEFT JOIN LATERAL (
                   SELECT SUM(fine.amount) AS amount
                     FROM app.late_fee_waiver_request r
                     JOIN app.late_fee_waiver w ON w.tenant_id=r.tenant_id
                      AND w.late_fee_waiver_request_id=r.late_fee_waiver_request_id
                     JOIN app.ledger_entry fine ON fine.tenant_id=w.tenant_id
                      AND fine.ledger_entry_id=w.late_fee_ledger_entry_id
                    WHERE r.tenant_id=v.tenant_id AND r.student_installment_id=v.student_installment_id
                      AND r.status='REQUESTED') waiting ON true
             WHERE v.tenant_id=:t AND v.institution_id=:i AND v.status IN ('ISSUED','OVERDUE') AND v.late_fee_amount > 0
               AND (:q = '' OR position(lower(:q) IN lower(sp.full_name)) > 0
                    OR position(lower(:q) IN lower(sp.student_code)) > 0)
             ORDER BY v.due_date, sp.full_name, v.installment_no
             LIMIT %d
            """.formatted(LIST_LIMIT), new MapSqlParameterSource("t", tenantId).addValue("i", institutionId)
                .addValue("q", q == null ? "" : q.trim()));
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listWaivers(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        access.requireRead(tenantId, actor, institutionId);
        return jdbc.queryForList("""
            SELECT r.late_fee_waiver_request_id AS "id", r.approval_request_id AS "approvalRequestId",
                   r.student_installment_id AS "studentInstallmentId", sp.full_name AS "studentName",
                   sp.student_code AS "studentCode", si.installment_no AS "installmentNumber", si.due_date AS "dueDate",
                   r.reason, r.status, r.created_at AS "requestedAt", r.updated_at AS "updatedAt",
                   lines.amount, lines.fined_until AS "finedUntil", decision.remark AS "decisionRemark"
              FROM app.late_fee_waiver_request r
              JOIN app.student_installment si ON si.tenant_id=r.tenant_id AND si.student_installment_id=r.student_installment_id
              JOIN app.student_fee_account sfa ON sfa.tenant_id=si.tenant_id AND sfa.student_fee_account_id=si.student_fee_account_id
              JOIN app.student_profile sp ON sp.tenant_id=sfa.tenant_id AND sp.student_profile_id=sfa.student_profile_id
              JOIN LATERAL (SELECT SUM(fine.amount) AS amount, MAX(fine.posting_date) AS fined_until
                              FROM app.late_fee_waiver w
                              JOIN app.ledger_entry fine ON fine.tenant_id=w.tenant_id AND fine.ledger_entry_id=w.late_fee_ledger_entry_id
                             WHERE w.tenant_id=r.tenant_id AND w.late_fee_waiver_request_id=r.late_fee_waiver_request_id) lines ON true
              LEFT JOIN LATERAL (SELECT s.remark FROM app.approval_step s
                                  WHERE s.tenant_id=r.tenant_id AND s.approval_request_id=r.approval_request_id
                                    AND s.decision='REJECTED' ORDER BY s.step_no DESC LIMIT 1) decision ON true
             WHERE r.tenant_id=:t AND r.institution_id=:i
             ORDER BY r.created_at DESC, r.late_fee_waiver_request_id
             LIMIT %d
            """.formatted(LIST_LIMIT), new MapSqlParameterSource("t", tenantId).addValue("i", institutionId));
    }

    @Transactional
    public Map<String, Object> request(UUID tenantId, TenantPrincipal actor, WaiverInput input) {
        if (input == null || input.studentInstallmentId() == null) {
            throw new IllegalArgumentException("Choose the instalment.");
        }
        String reason = input.reason() == null ? "" : input.reason().trim();
        if (reason.isEmpty() || reason.length() > 500) {
            throw new BusinessRuleViolationException("LATE_FEE_WAIVER_INVALID", "Give a reason of up to 500 letters.", "reason");
        }
        MapSqlParameterSource key = new MapSqlParameterSource("t", tenantId).addValue("si", input.studentInstallmentId());
        UUID institutionId = jdbc.queryForList("SELECT institution_id FROM app.student_installment WHERE tenant_id=:t AND student_installment_id=:si",
                key, UUID.class).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Instalment not found."));
        access.require(tenantId, actor, REQUEST_ACTION, institutionId);

        // Two people asking at once, a payment and the nightly run all wait for this lock.
        String status = jdbc.queryForObject("SELECT status FROM app.student_installment WHERE tenant_id=:t AND student_installment_id=:si FOR UPDATE",
                key, String.class);
        if (!"UNPAID".equals(status)) {
            throw new BusinessRuleViolationException("LATE_FEE_WAIVER_NOT_OPEN",
                    "This fee is no longer unpaid, so its late fee cannot be waived.");
        }
        Boolean waiting = jdbc.queryForObject("""
            SELECT EXISTS (SELECT 1 FROM app.late_fee_waiver_request
             WHERE tenant_id=:t AND student_installment_id=:si AND status='REQUESTED')
            """, key, Boolean.class);
        if (Boolean.TRUE.equals(waiting)) {
            throw new BusinessRuleViolationException("LATE_FEE_WAIVER_WAITING",
                    "A waiver request for this late fee is already waiting for approval.");
        }
        List<Map<String, Object>> fines = jdbc.queryForList("""
            SELECT l.ledger_entry_id, l.amount FROM app.ledger_entry l
             WHERE l.tenant_id=:t AND l.student_installment_id=:si AND l.entry_type='LATE_FEE'
               AND NOT EXISTS (SELECT 1 FROM app.late_fee_waiver w WHERE w.tenant_id=l.tenant_id
                                  AND w.late_fee_ledger_entry_id=l.ledger_entry_id AND w.status <> 'REJECTED')
             ORDER BY l.posting_date
            """, key);
        if (fines.isEmpty()) {
            throw new BusinessRuleViolationException("LATE_FEE_WAIVER_NOTHING", "There is no late fee left to waive on this instalment.");
        }
        BigDecimal amount = fines.stream().map(f -> (BigDecimal) f.get("amount")).reduce(BigDecimal.ZERO, BigDecimal::add);
        String activeRole = TenantContext.currentActiveRoleCode();
        if (activeRole == null || activeRole.isBlank()) {
            throw new BusinessRuleViolationException("ACTIVE_ROLE_REQUIRED",
                    "Select the active Accountant role before asking for a late fee waiver.");
        }

        UUID requestId = UUID.randomUUID();
        UUID approvalRequestId = UUID.randomUUID();
        UUID actorId = actor.userAccountId();
        Instant now = Instant.now();
        approvalRequests.saveAndFlush(ApprovalRequest.builder()
                .id(new ApprovalRequestId(tenantId, approvalRequestId))
                .institutionId(institutionId).processCode(PROCESS).subjectType(PROCESS).subjectId(requestId)
                .requestedByUserId(actorId).requesterActiveRole(activeRole)
                .status("PENDING").currentStepNo((short) 1)
                .createdAt(now).createdBy(actorId).updatedAt(now).updatedBy(actorId).rowVersion(1).build());
        MapSqlParameterSource row = new MapSqlParameterSource("t", tenantId).addValue("id", requestId)
                .addValue("i", institutionId).addValue("si", input.studentInstallmentId()).addValue("reason", reason)
                .addValue("actor", actorId).addValue("approval", approvalRequestId);
        jdbc.update("""
            INSERT INTO app.late_fee_waiver_request (tenant_id, late_fee_waiver_request_id, institution_id,
                   student_installment_id, reason, requested_by, approval_request_id, created_by, updated_by)
            VALUES (:t, :id, :i, :si, :reason, :actor, :approval, :actor, :actor)
            """, row);
        jdbc.batchUpdate("""
            INSERT INTO app.late_fee_waiver (tenant_id, late_fee_waiver_id, institution_id, late_fee_ledger_entry_id,
                   late_fee_waiver_request_id, reason, requested_by, approval_request_id, status, created_by, updated_by)
            VALUES (:t, gen_random_uuid(), :i, :fine, :id, :reason, :actor, :approval, 'REQUESTED', :actor, :actor)
            """, fines.stream().map(f -> new MapSqlParameterSource(row.getValues()).addValue("fine", f.get("ledger_entry_id")))
                .toArray(MapSqlParameterSource[]::new));

        List<String> steps = schoolApprovals.stepRoles(tenantId, institutionId, Kind.MONEY, activeRole);
        if (steps == null) steps = collegeApprovals.stepRoles(tenantId, institutionId, Kind.MONEY, activeRole);
        if (steps == null) steps = List.of(primaryApprover(tenantId));
        schoolApprovals.insertSteps(tenantId, approvalRequestId, steps, actorId, OffsetDateTime.ofInstant(now, ZoneOffset.UTC));

        audit.record(new AuditEntry(AuditEventType.CREATE, REQUEST_ACTION, "late_fee_waiver_request", requestId, institutionId,
                null, Map.of("student_installment_id", input.studentInstallmentId().toString(), "amount", amount,
                        "status", "REQUESTED"), fines.size(), "F", "SUCCESS"));
        return Map.of("id", requestId, "approvalRequestId", approvalRequestId, "status", "REQUESTED", "amount", amount,
                "approvalChain", StandaloneSchoolApprovals.chainWords(steps));
    }

    /**
     * PO-T04, as for a concession: Management; the Trustees when nobody holds Management; and with neither, the
     * Management step rolls down to the Principal or the designated financial approver (ApprovalRouting).
     */
    private String primaryApprover(UUID tenantId) {
        return jdbc.queryForList("""
            SELECT rd.role_code
              FROM app.user_role_assignment ura
              JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
             WHERE ura.tenant_id=:t AND ura.scope_type='TENANT' AND ura.status='ACTIVE' AND rd.status='ACTIVE'
               AND rd.role_code IN ('MANAGEMENT','GOVERNING_BODY_APPROVER')
               AND (ura.effective_from IS NULL OR ura.effective_from <= now())
               AND (ura.effective_to IS NULL OR ura.effective_to > now())
             ORDER BY CASE rd.role_code WHEN 'MANAGEMENT' THEN 1 ELSE 2 END
             LIMIT 1
            """, Map.of("t", tenantId), String.class).stream().findFirst().orElse("MANAGEMENT");
    }
}
