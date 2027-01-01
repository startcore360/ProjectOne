package com.edu360.api.finance;

import com.edu360.api.approval.ApprovalOutcomeHandler;
import com.edu360.api.approval.ApprovalRequest;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.exception.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The end of a scholarship list approval. Approved: each student's scholarship is split evenly over the unpaid
 * instalments (UD-61, see {@link ScholarshipFees}) and posted as SCHOLARSHIP credits. Rejected or taken back: the
 * Accountant can correct the list and send it again.
 *
 * WHY locks: the list is locked first, so two approvals at the same time post once. Then the instalments are locked in
 * the order the payment services use, so a payment and the scholarship never both use the old amount due.
 * All or nothing: any failure undoes the decision too.
 */
@Component
@RequiredArgsConstructor
public class ScholarshipListApprovalOutcomeHandler implements ApprovalOutcomeHandler {
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private final NamedParameterJdbcTemplate jdbc;
    private final AuditLogService audit;
    private final ScholarshipFees fees;

    private record Target(UUID institutionId, String status, UUID sessionId, UUID feeHeadId, String schemeName) {}

    @Override
    public boolean supports(ApprovalRequest request) {
        return ScholarshipApprovalRequests.PROCESS.equalsIgnoreCase(request.getProcessCode())
                && ScholarshipApprovalRequests.SUBJECT.equalsIgnoreCase(request.getSubjectType());
    }

    @Override
    @Transactional
    public void apply(UUID tenantId, ApprovalRequest request, boolean approved, UUID actorUserId) {
        UUID listId = request.getSubjectId();
        MapSqlParameterSource scope = new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("listId", listId)
                .addValue("actorId", actorUserId);
        Target list = jdbc.query("""
            SELECT l.institution_id, l.status, s.academic_session_id, s.fee_head_id, s.scheme_name
              FROM app.scholarship_award_list l
              JOIN app.scholarship_scheme s ON s.tenant_id=l.tenant_id AND s.scholarship_scheme_id=l.scholarship_scheme_id
             WHERE l.tenant_id=:tenantId AND l.list_id=:listId
             FOR UPDATE OF l
            """, scope, (rs, n) -> new Target(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                rs.getObject(4, UUID.class), rs.getString(5))).stream().findFirst().orElse(null);
        if (list == null || !"PENDING_APPROVAL".equals(list.status())) {
            throw new BusinessRuleViolationException("SCHOLARSHIP_LIST_NOT_PENDING",
                    "This scholarship list is not waiting for approval any more.");
        }

        BigDecimal applied = BigDecimal.ZERO, unused = BigDecimal.ZERO;
        int students = 0;
        if (approved) {
            List<ScholarshipFees.Award> awards = fees.awards(tenantId, listId);
            students = awards.size();
            Map<UUID, ScholarshipFees.StudentFees> dues = fees.read(tenantId, list.institutionId(), list.sessionId(),
                    awards.stream().map(ScholarshipFees.Award::profileId).toList(), true);
            LocalDate today = LocalDate.now(INDIA);
            List<MapSqlParameterSource> entries = new ArrayList<>(), results = new ArrayList<>();
            Set<UUID> reduced = new HashSet<>();
            for (ScholarshipFees.Award award : awards) {
                ScholarshipFees.Plan plan = ScholarshipFees.plan(award.computed(), list.feeHeadId(),
                        dues.getOrDefault(award.profileId(), ScholarshipFees.StudentFees.NONE), award.left());
                for (ScholarshipFees.Part part : plan.parts()) {
                    reduced.add(part.instalment().id());
                    entries.add(new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("entryId", UUID.randomUUID())
                            .addValue("institutionId", list.institutionId()).addValue("accountId", part.instalment().accountId())
                            .addValue("sessionId", list.sessionId()).addValue("year", FinanceCalendar.financialYearStartYear(today))
                            .addValue("today", today).addValue("amount", part.amount()).addValue("feeHeadId", part.feeHeadId())
                            .addValue("installmentId", part.instalment().id()).addValue("awardId", award.id())
                            .addValue("narrative", "Scholarship: " + list.schemeName()).addValue("actorId", actorUserId));
                }
                results.add(new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("awardId", award.id())
                        .addValue("applied", plan.applied()).addValue("actorId", actorUserId)
                        .addValue("reason", plan.unused().signum() == 0 ? null : plan.unusedReason()));
                applied = applied.add(plan.applied());
                unused = unused.add(plan.unused());
            }
            if (!entries.isEmpty()) post(tenantId, list, today, entries, reduced, actorUserId);
            jdbc.batchUpdate("""
                UPDATE app.scholarship_award
                   SET applied_amount=:applied, unused_reason=:reason, updated_at=now(), updated_by=:actorId
                 WHERE tenant_id=:tenantId AND scholarship_award_id=:awardId
                """, results.toArray(MapSqlParameterSource[]::new));
        }

        String status = approved ? "APPROVED" : "REJECTED";
        jdbc.update("""
            UPDATE app.scholarship_award_list SET status=:status, updated_at=now(), updated_by=:actorId
             WHERE tenant_id=:tenantId AND list_id=:listId
            """, scope.addValue("status", status));
        audit.record(new AuditEntry(AuditEventType.APPROVAL, "SCHOLARSHIP_LIST_APPROVE", ScholarshipApprovalRequests.SUBJECT,
                listId, list.institutionId(), Map.of("status", "PENDING_APPROVAL"),
                approved ? Map.of("status", status, "appliedAmount", applied, "unusedAmount", unused) : Map.of("status", status),
                students, "F", "SUCCESS"));
    }

    private void post(UUID tenantId, Target list, LocalDate today, List<MapSqlParameterSource> entries, Set<UUID> reduced, UUID actorUserId) {
        // The database refuses a locked month too; this gives the approver a message that says what to do.
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT app.is_period_locked(:tenantId, :institutionId, :today)",
                new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", list.institutionId())
                        .addValue("today", today), Boolean.class))) {
            throw new BusinessRuleViolationException("SCHOLARSHIP_PERIOD_LOCKED",
                    "This month's accounts are locked, so the scholarship cannot be taken off the fees now. "
                            + "Unlock the month, or approve next month. The list keeps waiting.");
        }
        jdbc.batchUpdate("""
            INSERT INTO app.ledger_entry
              (tenant_id, ledger_entry_id, institution_id, student_fee_account_id, academic_session_id, financial_year,
               posting_date, entry_type, direction, amount, currency_code, fee_head_id, student_installment_id,
               scholarship_award_id, narrative, created_by, updated_by)
            VALUES (:tenantId, :entryId, :institutionId, :accountId, :sessionId, :year, :today, 'SCHOLARSHIP', 'CREDIT',
                    :amount, 'INR', :feeHeadId, :installmentId, :awardId, :narrative, :actorId, :actorId)
            """, entries.toArray(MapSqlParameterSource[]::new));
        // An instalment with nothing left to pay is settled, or it would stay "unpaid" with an amount due of zero.
        jdbc.update("""
            UPDATE app.student_installment si
               SET status='PAID', settled_by='CREDIT', paid_at=now(), updated_at=now(), updated_by=:actorId
             WHERE si.tenant_id=:tenantId AND si.student_installment_id IN (:ids) AND si.status='UNPAID'
               AND EXISTS (SELECT 1 FROM app.v_installment_net_due d
                            WHERE d.tenant_id=si.tenant_id AND d.student_installment_id=si.student_installment_id AND d.net_due<=0)
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("ids", reduced).addValue("actorId", actorUserId));
    }
}
