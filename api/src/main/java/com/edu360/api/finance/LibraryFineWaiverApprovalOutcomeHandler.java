package com.edu360.api.finance;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class LibraryFineWaiverApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final JdbcTemplate jdbc;
    private final AuditLogService audit;

    @Override
    public boolean supports(ApprovalRequest request) {
        return request != null
                && "LIBRARY_FINE_WAIVER".equalsIgnoreCase(request.getProcessCode())
                && "LIBRARY_FINE_WAIVER".equalsIgnoreCase(request.getSubjectType());
    }

    @Override
    @Transactional
    public void apply(UUID tenantId, ApprovalRequest request, boolean approved, UUID actorUserId) {
        Map<String,Object> waiver = jdbc.query("""
                SELECT id,institution_id,fine_id,requested_by_user_id,status,approval_request_id
                  FROM app.library_fine_waiver
                 WHERE tenant_id=? AND id=? FOR UPDATE
                """, (ResultSetExtractor<Map<String,Object>>) rs -> {
                    if (!rs.next()) return null;
                    return Map.of("id",rs.getObject("id",UUID.class),
                            "institutionId",rs.getObject("institution_id",UUID.class),
                            "fineId",rs.getObject("fine_id",UUID.class),
                            "requestedBy",rs.getObject("requested_by_user_id",UUID.class),
                            "status",rs.getString("status"),
                            "approvalRequestId",rs.getObject("approval_request_id",UUID.class));
                }, tenantId, request.getSubjectId());
        if (waiver == null || !"PENDING".equals(waiver.get("status"))) {
            throw new BusinessRuleViolationException("LIBRARY_FINE_WAIVER_NOT_PENDING",
                    "The library fine waiver is missing or has already been decided.");
        }
        if (actorUserId.equals(waiver.get("requestedBy"))) {
            throw new BusinessRuleViolationException("LIBRARY_FINE_WAIVER_SELF_APPROVAL_FORBIDDEN",
                    "The person who requested a library fine waiver cannot approve or reject it.");
        }
        UUID institutionId=(UUID)waiver.get("institutionId");
        UUID fineId=(UUID)waiver.get("fineId");
        String decisionReason=jdbc.query("""
                SELECT remark FROM app.approval_step
                 WHERE tenant_id=? AND approval_request_id=? AND acted_by_user_id=?
                 ORDER BY step_no DESC LIMIT 1
                """, (ResultSetExtractor<String>) rs -> rs.next()?rs.getString(1):null,
                tenantId,waiver.get("approvalRequestId"),actorUserId);
        if (decisionReason==null || decisionReason.isBlank()) {
            decisionReason=approved
                    ? "Approved through the PO-T04 fee concession approval workflow."
                    : "Rejected through the PO-T04 fee concession approval workflow.";
        }
        if (decisionReason.length()>1000) decisionReason=decisionReason.substring(0,1000);

        if (approved) {
            Map<String,Object> fine=jdbc.query("""
                    SELECT amount,amount_paid,waived_amount,status
                      FROM app.library_fine
                     WHERE id=? AND tenant_id=? AND institution_id=? FOR UPDATE
                    """, (ResultSetExtractor<Map<String,Object>>) rs -> {
                        if (!rs.next()) return null;
                        return Map.of("amount",rs.getBigDecimal("amount"),
                                "amountPaid",rs.getBigDecimal("amount_paid"),
                                "waivedAmount",rs.getBigDecimal("waived_amount"),
                                "status",rs.getString("status"));
                    },fineId,tenantId,institutionId);
            if (fine==null || !"OUTSTANDING".equals(fine.get("status"))) {
                throw new BusinessRuleViolationException("LIBRARY_FINE_NOT_OUTSTANDING",
                        "The library fine is no longer outstanding and cannot be waived.");
            }
            BigDecimal outstanding=((BigDecimal)fine.get("amount"))
                    .subtract((BigDecimal)fine.get("amountPaid"))
                    .subtract((BigDecimal)fine.get("waivedAmount"));
            if (outstanding.signum()<=0) {
                throw new BusinessRuleViolationException("LIBRARY_FINE_NOT_OUTSTANDING",
                        "The library fine has no remaining balance to waive.");
            }
            int changed=jdbc.update("""
                    UPDATE app.library_fine
                       SET waived_amount=waived_amount+?
                     WHERE id=? AND tenant_id=? AND institution_id=? AND status='OUTSTANDING'
                       AND amount-amount_paid-waived_amount>=?
                    """,outstanding,fineId,tenantId,institutionId,outstanding);
            if (changed!=1) throw new BusinessRuleViolationException("LIBRARY_FINE_CHANGED",
                    "The library fine changed while approval was pending. Refresh the fine and submit a new request if needed.");
        }
        int updated=jdbc.update("""
                UPDATE app.library_fine_waiver
                   SET status=?,decided_by_user_id=?,decided_at=now(),decision_reason=?
                 WHERE tenant_id=? AND institution_id=? AND id=? AND status='PENDING'
                """,approved?"APPROVED":"REJECTED",actorUserId,decisionReason,tenantId,institutionId,waiver.get("id"));
        if (updated!=1) throw new BusinessRuleViolationException("LIBRARY_FINE_WAIVER_CHANGED",
                "The waiver request was already decided. Refresh the approval inbox.");
        audit.record(AuditEventType.APPROVAL,"CONCESSION_APPROVE","LIBRARY_FINE_WAIVER",
                (UUID)waiver.get("id"),institutionId,
                Map.of("status","PENDING"),Map.of("status",approved?"APPROVED":"REJECTED",
                        "reason",decisionReason),1,"P","SUCCESS");
    }
}
