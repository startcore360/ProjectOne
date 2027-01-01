package com.edu360.api.finance;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.time.TenantClock;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies the last decision on a late fee waiver (LATE_FEE_WAIVER_APPROVE). Approved: one LATE_FEE_WAIVER credit per
 * covered fine entry. Rejected or withdrawn: the fine stays and it can be asked for again.
 */
@Component
@RequiredArgsConstructor
public class LateFeeWaiverApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private final NamedParameterJdbcTemplate jdbc;
    private final AuditLogService audit;
    private final TenantClock clock;

    @Override
    public boolean supports(ApprovalRequest request) {
        return LateFeeWaiverService.PROCESS.equalsIgnoreCase(request.getProcessCode())
                && LateFeeWaiverService.PROCESS.equalsIgnoreCase(request.getSubjectType());
    }

    @Override
    @Transactional
    public void apply(UUID tenantId, ApprovalRequest request, boolean approved, UUID actorUserId) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("id", request.getSubjectId())
                .addValue("actor", actorUserId);
        // Locked, so the second of two approvers at the same moment sees the decision of the first.
        Map<String, Object> waiver = jdbc.queryForList("""
            SELECT institution_id, student_installment_id, status FROM app.late_fee_waiver_request
             WHERE tenant_id=:t AND late_fee_waiver_request_id=:id FOR UPDATE
            """, p).stream().findFirst().orElse(null);
        if (waiver == null || !"REQUESTED".equals(waiver.get("status"))) {
            throw refuse("LATE_FEE_WAIVER_NOT_PENDING", "This late fee waiver is missing or has already been decided.");
        }
        UUID institutionId = (UUID) waiver.get("institution_id");
        String outcome = approved ? "APPROVED" : "CANCELLED".equalsIgnoreCase(request.getStatus()) ? "CANCELLED" : "REJECTED";
        if (approved) post(p.addValue("si", waiver.get("student_installment_id")), tenantId, institutionId);
        int lines = jdbc.update("""
            UPDATE app.late_fee_waiver SET status=:line, updated_by=:actor, updated_at=now()
             WHERE tenant_id=:t AND late_fee_waiver_request_id=:id AND status='REQUESTED'
            """, p.addValue("line", approved ? "APPROVED" : "REJECTED"));
        jdbc.update("""
            UPDATE app.late_fee_waiver_request SET status=:outcome, updated_by=:actor, updated_at=now()
             WHERE tenant_id=:t AND late_fee_waiver_request_id=:id
            """, p.addValue("outcome", outcome));
        audit.record(new AuditEntry(AuditEventType.APPROVAL,
                "CANCELLED".equals(outcome) ? LateFeeWaiverService.REQUEST_ACTION : "LATE_FEE_WAIVER_APPROVE",
                "late_fee_waiver_request", request.getSubjectId(), institutionId, Map.of("status", "REQUESTED"),
                Map.of("status", outcome), lines, "F", "SUCCESS"));
    }

    private void post(MapSqlParameterSource p, UUID tenantId, UUID institutionId) {
        LocalDate today = clock.today(tenantId);
        p.addValue("i", institutionId).addValue("today", today)
                .addValue("fy", FinanceCalendar.financialYearStartYear(today));
        String status = jdbc.queryForObject("""
            SELECT status FROM app.student_installment WHERE tenant_id=:t AND student_installment_id=:si FOR UPDATE
            """, p, String.class);
        if (!"UNPAID".equals(status)) {
            throw refuse("LATE_FEE_WAIVER_NOT_OPEN",
                    "This fee was paid or cancelled while the request was waiting, so the late fee cannot be waived now. Refunds are not part of this version. Reject the request.");
        }
        Map<String, Object> facts = jdbc.queryForMap("""
            SELECT app.is_period_locked(:t, :i, :today) AS locked,
                   EXISTS (SELECT 1 FROM app.payment_intent_item item
                             JOIN app.payment pay ON pay.tenant_id=item.tenant_id AND pay.payment_id=item.payment_id
                            WHERE item.tenant_id=:t AND item.student_installment_id=:si AND pay.method='GATEWAY'
                              AND pay.status IN ('STARTED','PENDING') AND pay.expires_at > now()) AS paying,
                   (SELECT net_due FROM app.v_installment_net_due WHERE tenant_id=:t AND student_installment_id=:si) AS net_due,
                   (SELECT SUM(fine.amount) FROM app.late_fee_waiver w
                      JOIN app.ledger_entry fine ON fine.tenant_id=w.tenant_id AND fine.ledger_entry_id=w.late_fee_ledger_entry_id
                     WHERE w.tenant_id=:t AND w.late_fee_waiver_request_id=:id) AS amount
            """, p);
        if (Boolean.TRUE.equals(facts.get("locked"))) {
            throw refuse("PERIOD_LOCKED", "This month is locked in the fee ledger. Unlock the month, or approve after it ends.");
        }
        if (Boolean.TRUE.equals(facts.get("paying"))) {
            throw refuse("LATE_FEE_WAIVER_PAYMENT_OPEN",
                    "The family is paying this fee online right now. Try again in about 15 minutes.");
        }
        if (((BigDecimal) facts.get("amount")).compareTo((BigDecimal) facts.get("net_due")) > 0) {
            throw refuse("LATE_FEE_WAIVER_EXCEEDS_DUE",
                    "A discount already covers part of this fee, so the late fee to waive is more than what is left to pay. Reject the request.");
        }
        jdbc.update("""
            INSERT INTO app.ledger_entry (tenant_id, ledger_entry_id, institution_id, student_fee_account_id,
                   academic_session_id, financial_year, posting_date, entry_type, direction, amount, currency_code,
                   student_installment_id, late_fee_waiver_id, narrative, created_by, updated_by)
            SELECT fine.tenant_id, gen_random_uuid(), fine.institution_id, fine.student_fee_account_id,
                   fine.academic_session_id, :fy, :today, 'LATE_FEE_WAIVER', 'CREDIT', fine.amount, fine.currency_code,
                   fine.student_installment_id, w.late_fee_waiver_id,
                   'Late fee of ' || to_char(fine.posting_date, 'DD Mon YYYY') || ' waived', :actor, :actor
              FROM app.late_fee_waiver w
              JOIN app.ledger_entry fine ON fine.tenant_id=w.tenant_id AND fine.ledger_entry_id=w.late_fee_ledger_entry_id
             WHERE w.tenant_id=:t AND w.late_fee_waiver_request_id=:id AND w.status='REQUESTED'
            """, p);
    }

    private static BusinessRuleViolationException refuse(String code, String message) {
        return new BusinessRuleViolationException(code, message);
    }
}
