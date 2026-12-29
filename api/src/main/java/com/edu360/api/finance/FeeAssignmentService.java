package com.edu360.api.finance;

import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FeeAssignmentService {
    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final AuditLogService audit;

    @Transactional
    public Map<String, Object> assign(UUID tenantId, TenantPrincipal actor, UUID feeStructureId,
            FeeAssignmentRequest request) {
        if (request.enrollmentIds() == null || request.enrollmentIds().isEmpty()
                || request.enrollmentIds().size() > 500
                || new HashSet<>(request.enrollmentIds()).size() != request.enrollmentIds().size()) {
            throw new BusinessRuleViolationException("FEE_ASSIGNMENT_ENROLLMENTS_INVALID",
                    "Select 1–500 different enrolled students.");
        }
        Map<String, Object> structure = jdbc.query("""
            SELECT institution_id, academic_session_id, program_year_id, class_id, semester_id,
                   applies_from_date, status
              FROM app.fee_structure
             WHERE tenant_id=:tenantId AND fee_structure_id=:structureId
             FOR UPDATE
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("structureId", feeStructureId), rs -> {
                if (!rs.next()) return null;
                Map<String, Object> row = new java.util.HashMap<>();
                row.put("institutionId", rs.getObject("institution_id", UUID.class));
                row.put("sessionId", rs.getObject("academic_session_id", UUID.class));
                row.put("programYearId", rs.getObject("program_year_id", UUID.class));
                row.put("classId", rs.getObject("class_id", UUID.class));
                row.put("semesterId", rs.getObject("semester_id", UUID.class));
                row.put("appliesFrom", rs.getDate("applies_from_date") == null
                        ? LocalDate.now() : rs.getDate("applies_from_date").toLocalDate());
                row.put("status", rs.getString("status"));
                return row;
            });
        if (structure == null) throw new ResourceNotFoundException("Fee structure not found.");
        if (!"LIVE".equals(structure.get("status"))) {
            throw new BusinessRuleViolationException("FEE_STRUCTURE_NOT_LIVE",
                    "Only an approved LIVE fee structure can be assigned to students.");
        }
        UUID institutionId = (UUID) structure.get("institutionId");
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()),
                "FEE_STRUCTURE_CREATE", RbacScope.institution(institutionId), RbacTarget.NONE);

        int assigned = 0;
        int invoices = 0;
        for (UUID enrollmentId : request.enrollmentIds()) {
            UUID studentProfileId = jdbc.query("""
                SELECT e.student_profile_id
                  FROM app.student_enrollment e
                  JOIN app.section s
                    ON s.tenant_id=e.tenant_id AND s.section_id=e.section_id
                  LEFT JOIN app.semester sem
                    ON sem.tenant_id=s.tenant_id AND sem.semester_id=s.semester_id
                 WHERE e.tenant_id=:tenantId
                   AND e.enrollment_id=:enrollmentId
                   AND e.institution_id=:institutionId
                   AND e.academic_session_id=:sessionId
                   AND e.outcome='IN_PROGRESS'
                   AND (e.ended_on IS NULL OR e.ended_on >= :effectiveFrom)
                   AND s.status='ACTIVE'
                   AND (
                       (CAST(:programYearId AS uuid) IS NOT NULL AND sem.program_year_id=:programYearId)
                       OR (CAST(:semesterId AS uuid) IS NOT NULL AND sem.semester_id=:semesterId)
                       OR (CAST(:classId AS uuid) IS NOT NULL AND s.class_id=:classId)
                   )
                """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                        .addValue("enrollmentId", enrollmentId).addValue("institutionId", institutionId)
                        .addValue("sessionId", structure.get("sessionId"))
                        .addValue("effectiveFrom", structure.get("appliesFrom"))
                        .addValue("programYearId", structure.get("programYearId"))
                        .addValue("semesterId", structure.get("semesterId"))
                        .addValue("classId", structure.get("classId")),
                    rs -> rs.next() ? rs.getObject(1, UUID.class) : null);
            if (studentProfileId == null) {
                throw new BusinessRuleViolationException("FEE_ASSIGNMENT_ENROLLMENT_MISMATCH",
                        "A selected student is not actively enrolled in the fee structure's institution, academic year and class/programme. Refresh the student list and contact the institution office if this appears incorrect.");
            }

            jdbc.update("""
                INSERT INTO app.student_fee_account
                    (tenant_id, student_fee_account_id, student_profile_id, status, currency_code, created_by, updated_by)
                VALUES (:tenantId, :accountId, :studentProfileId, 'ACTIVE', 'INR', :actorId, :actorId)
                ON CONFLICT (tenant_id, student_profile_id) DO NOTHING
                """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                        .addValue("accountId", UUID.randomUUID()).addValue("studentProfileId", studentProfileId)
                        .addValue("actorId", actor.userAccountId()));

            Map<String, Object> account = jdbc.query("""
                SELECT student_fee_account_id, status
                  FROM app.student_fee_account
                 WHERE tenant_id=:tenantId AND student_profile_id=:studentProfileId
                 FOR UPDATE
                """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                        .addValue("studentProfileId", studentProfileId), rs -> {
                    if (!rs.next()) return null;
                    return Map.of("accountId", rs.getObject("student_fee_account_id", UUID.class),
                            "status", rs.getString("status"));
                });
            if (account == null) throw new IllegalStateException("Student fee account could not be created.");
            if (!"ACTIVE".equals(account.get("status"))) {
                throw new BusinessRuleViolationException("STUDENT_FEE_ACCOUNT_CLOSED",
                        "A closed student fee account cannot receive a new fee assignment.");
            }
            UUID accountId = (UUID) account.get("accountId");

            int assignmentInsert = jdbc.update("""
                INSERT INTO app.fee_assignment
                    (tenant_id, fee_assignment_id, institution_id, student_fee_account_id,
                     enrollment_id, fee_structure_id, proration_factor, effective_from, status,
                     created_by, updated_by)
                VALUES
                    (:tenantId, :assignmentId, :institutionId, :accountId,
                     :enrollmentId, :structureId, 1.0000, :effectiveFrom, 'ACTIVE',
                     :actorId, :actorId)
                ON CONFLICT (tenant_id, enrollment_id, fee_structure_id) WHERE status='ACTIVE' DO NOTHING
                """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                        .addValue("assignmentId", UUID.randomUUID()).addValue("institutionId", institutionId)
                        .addValue("accountId", accountId).addValue("enrollmentId", enrollmentId)
                        .addValue("structureId", feeStructureId).addValue("effectiveFrom", structure.get("appliesFrom"))
                        .addValue("actorId", actor.userAccountId()));
            if (assignmentInsert == 1) assigned++;

            Map<String, Object> assignment = jdbc.query("""
                SELECT fee_assignment_id, proration_factor
                  FROM app.fee_assignment
                 WHERE tenant_id=:tenantId AND enrollment_id=:enrollmentId
                   AND fee_structure_id=:structureId AND status='ACTIVE'
                """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                        .addValue("enrollmentId", enrollmentId).addValue("structureId", feeStructureId), rs -> {
                    if (!rs.next()) return null;
                    return Map.of("assignmentId", rs.getObject("fee_assignment_id", UUID.class),
                            "prorationFactor", rs.getBigDecimal("proration_factor"));
                });
            if (assignment == null) throw new IllegalStateException("Fee assignment could not be resolved.");
            UUID assignmentId = (UUID) assignment.get("assignmentId");

            invoices += jdbc.update("""
                INSERT INTO app.student_installment
                    (tenant_id, student_installment_id, institution_id, student_fee_account_id,
                     fee_assignment_id, installment_no, due_date, billed_amount, status, created_by, updated_by)
                SELECT :tenantId, gen_random_uuid(), :institutionId, :accountId,
                       :assignmentId, t.installment_no, t.due_date,
                       ROUND(t.amount * :prorationFactor, 2), 'UNPAID', :actorId, :actorId
                  FROM app.fee_structure_installment t
                 WHERE t.tenant_id=:tenantId AND t.fee_structure_id=:structureId
                ON CONFLICT (tenant_id, fee_assignment_id, installment_no) DO NOTHING
                """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                        .addValue("institutionId", institutionId).addValue("accountId", accountId)
                        .addValue("assignmentId", assignmentId)
                        .addValue("prorationFactor", assignment.get("prorationFactor"))
                        .addValue("actorId", actor.userAccountId()).addValue("structureId", feeStructureId));
        }

        audit.record(AuditEventType.CREATE, null, actor.userAccountId().toString(), tenantId.toString(),
                "Fee structure " + feeStructureId + " assigned to " + assigned
                        + " enrollments; " + invoices + " installment invoices created.");
        return Map.of("feeStructureId", feeStructureId, "enrollmentsAssigned", assigned,
                "invoicesCreated", invoices, "status", "ASSIGNED");
    }


    /**
     * Minimal C8 posting seam for assessed charges originating outside fee setup.
     * The source identity is the idempotency key; the canonical ledger is written only here.
     */
    @Transactional
    public UUID postExtraCharge(UUID tenantId, UUID institutionId, UUID studentProfileId,
            java.math.BigDecimal amount, String feeStructureReference, String sourceType,
            UUID sourceId, UUID actorUserId) {
        if (amount == null || amount.signum() <= 0 || sourceId == null
                || sourceType == null || !List.of("LIBRARY_FINE", "TRANSPORT_STOP").contains(sourceType)) {
            throw new BusinessRuleViolationException("FEE_EXTRA_CHARGE_INVALID",
                    "The C8 charge was not posted because the amount or source record is missing or unsupported. Next: verify the assessed charge and linked source, then retry. Contact the institution Accounts office.");
        }
        String sourceKey = sourceType + ":" + sourceId;
        String legacyNarrative = "C16_EXTRA_CHARGE:" + sourceKey;
        String chargeNarrative = "LIBRARY_FINE".equals(sourceType) ? "Library fine charge" : "Transport stop charge";
        UUID installmentId = extraChargeInstallmentId(tenantId, sourceKey);
        jdbc.getJdbcTemplate().execute("SELECT pg_advisory_xact_lock(hashtextextended('" + tenantId
                + ":" + sourceKey + "', 0))");
        UUID existing = jdbc.query("""
                SELECT student_installment_id FROM app.ledger_entry
                 WHERE tenant_id=:tenantId AND entry_type IN ('CHARGE','LATE_FEE')
                   AND (student_installment_id=:installmentId OR narrative=:legacyNarrative)
                 ORDER BY created_at LIMIT 1
                """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                        .addValue("installmentId", installmentId).addValue("legacyNarrative", legacyNarrative),
                rs -> rs.next() ? rs.getObject(1, UUID.class) : null);
        if (existing != null) {
            if ("TRANSPORT_STOP".equals(sourceType)) {
                jdbc.update("""
                    INSERT INTO app.transport_fee_link
                      (id,tenant_id,institution_id,transport_allocation_id,student_profile_id,
                       student_installment_id,linked_by_user_id)
                    VALUES (:id,:tenantId,:institutionId,:allocationId,:studentProfileId,
                            :installmentId,:actorId)
                    ON CONFLICT (tenant_id,transport_allocation_id) DO NOTHING
                    """, new MapSqlParameterSource().addValue("id", UUID.randomUUID())
                        .addValue("tenantId", tenantId).addValue("institutionId", institutionId)
                        .addValue("allocationId", sourceId).addValue("studentProfileId", studentProfileId)
                        .addValue("installmentId", existing).addValue("actorId", actorUserId));
            }
            return existing;
        }

        Map<String,Object> assignment = jdbc.query("""
            SELECT sfa.student_fee_account_id AS account_id, fa.fee_assignment_id,
                   fs.academic_session_id, fh.fee_head_id
              FROM app.student_profile sp
              JOIN app.student_fee_account sfa ON sfa.tenant_id=sp.tenant_id
                AND sfa.student_profile_id=sp.student_profile_id AND sfa.status='ACTIVE'
              JOIN app.fee_assignment fa ON fa.tenant_id=sfa.tenant_id
                AND fa.student_fee_account_id=sfa.student_fee_account_id AND fa.status='ACTIVE'
              JOIN app.fee_structure fs ON fs.tenant_id=fa.tenant_id
                AND fs.fee_structure_id=fa.fee_structure_id AND fs.status='LIVE'
              JOIN app.fee_structure_line fl ON fl.tenant_id=fs.tenant_id
                AND fl.institution_id=fs.institution_id AND fl.fee_structure_id=fs.fee_structure_id
              JOIN app.fee_head fh ON fh.tenant_id=fl.tenant_id
                AND fh.fee_head_id=fl.fee_head_id AND fh.status='ACTIVE'
             WHERE sp.tenant_id=:tenantId AND sp.institution_id=:institutionId
               AND sp.student_profile_id=:studentProfileId
               AND ((:referenceIsStructure AND fs.fee_structure_id::text=:reference)
                 OR (NOT :referenceIsStructure AND upper(fh.category)=:category))
             ORDER BY fa.effective_from DESC, fs.created_at DESC
             LIMIT 1
            """, new MapSqlParameterSource()
                .addValue("tenantId", tenantId).addValue("institutionId", institutionId)
                .addValue("studentProfileId", studentProfileId)
                .addValue("referenceIsStructure", isUuid(feeStructureReference))
                .addValue("reference", feeStructureReference)
                .addValue("category", "LIBRARY_FINE".equals(sourceType) ? "LIBRARY" : "TRANSPORT"),
                rs -> rs.next() ? Map.of("accountId", rs.getObject("account_id", UUID.class),
                        "assignmentId", rs.getObject("fee_assignment_id", UUID.class),
                        "sessionId", rs.getObject("academic_session_id", UUID.class),
                        "feeHeadId", rs.getObject("fee_head_id", UUID.class)) : null);
        if (assignment == null) {
            throw new BusinessRuleViolationException("FEE_EXTRA_CHARGE_STRUCTURE_NOT_FOUND",
                    "No active C8 fee assignment and matching fee head could be found for this student. Configure the relevant fee structure and contact the institution Accounts office.");
        }
        int installmentNo = jdbc.queryForObject("""
            SELECT COALESCE(MAX(installment_no),0)+1 FROM app.student_installment
             WHERE tenant_id=:tenantId AND fee_assignment_id=:assignmentId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                .addValue("assignmentId", assignment.get("assignmentId")), Integer.class);
        LocalDate postingDate = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        jdbc.update("""
            INSERT INTO app.student_installment
              (tenant_id,student_installment_id,institution_id,student_fee_account_id,
               fee_assignment_id,installment_no,due_date,billed_amount,status,created_by,updated_by)
            VALUES (:tenantId,:installmentId,:institutionId,:accountId,:assignmentId,
                    :installmentNo,:dueDate,:amount,'UNPAID',:actorId,:actorId)
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                .addValue("installmentId", installmentId).addValue("institutionId", institutionId)
                .addValue("accountId", assignment.get("accountId"))
                .addValue("assignmentId", assignment.get("assignmentId"))
                .addValue("installmentNo", installmentNo).addValue("dueDate", postingDate)
                .addValue("amount", amount).addValue("actorId", actorUserId));
        short financialYear = (short)(postingDate.getMonthValue() >= 4
                ? postingDate.getYear() : postingDate.getYear() - 1);
        jdbc.update("""
            INSERT INTO app.ledger_entry
              (tenant_id,ledger_entry_id,institution_id,student_fee_account_id,academic_session_id,
               financial_year,posting_date,entry_type,direction,amount,fee_head_id,
               student_installment_id,narrative,created_by,updated_by)
            VALUES (:tenantId,:ledgerId,:institutionId,:accountId,:sessionId,:financialYear,
                    :postingDate,'CHARGE','DEBIT',:amount,:feeHeadId,:installmentId,
                    :narrative,:actorId,:actorId)
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                .addValue("ledgerId", UUID.randomUUID()).addValue("institutionId", institutionId)
                .addValue("accountId", assignment.get("accountId"))
                .addValue("sessionId", assignment.get("sessionId"))
                .addValue("financialYear", financialYear).addValue("postingDate", postingDate)
                .addValue("amount", amount).addValue("feeHeadId", assignment.get("feeHeadId"))
                .addValue("installmentId", installmentId).addValue("narrative", chargeNarrative)
                .addValue("actorId", actorUserId));
        if ("TRANSPORT_STOP".equals(sourceType)) {
            jdbc.update("""
                INSERT INTO app.transport_fee_link
                  (id,tenant_id,institution_id,transport_allocation_id,student_profile_id,
                   student_installment_id,linked_by_user_id)
                VALUES (:id,:tenantId,:institutionId,:allocationId,:studentProfileId,
                        :installmentId,:actorId)
                ON CONFLICT (tenant_id,transport_allocation_id) DO NOTHING
                """, new MapSqlParameterSource().addValue("id", UUID.randomUUID())
                    .addValue("tenantId", tenantId).addValue("institutionId", institutionId)
                    .addValue("allocationId", sourceId).addValue("studentProfileId", studentProfileId)
                    .addValue("installmentId", installmentId).addValue("actorId", actorUserId));
        }
        audit.record(AuditEventType.CREATE, null, actorUserId.toString(), tenantId.toString(),
                "A " + ("LIBRARY_FINE".equals(sourceType) ? "library fine" : "transport stop") + " charge was posted to the student fee account. Why: the assessed source charge was linked to an active C8 fee assignment. Next: review the invoice. Contact the institution Accounts office if the amount is unexpected.");
        return installmentId;
    }

    /**
     * Reverses a C16 source charge through the canonical C8 ledger. The source row is locked and a deterministic reference-derived ledger identity plus advisory lock make retries idempotent.
     */
    @Transactional
    public boolean postReversalCredit(UUID tenantId, String sourceType, UUID sourceId,
            UUID referenceId, UUID actorUserId) {
        if (tenantId == null || sourceId == null || referenceId == null || actorUserId == null
                || sourceType == null || !List.of("LIBRARY_FINE", "TRANSPORT_STOP").contains(sourceType)) {
            throw new BusinessRuleViolationException("FEE_REVERSAL_INVALID",
                    "A C8 reversal credit was not posted because the source charge, reference or actor is missing or unsupported. Next: verify the linked charge and approval/cancellation reference, then retry. Contact the institution Accounts office.");
        }
        String sourceKey = sourceType + ":" + sourceId;
        String sourceNarrative = "C16_EXTRA_CHARGE:" + sourceKey;
        UUID sourceInstallmentId = extraChargeInstallmentId(tenantId, sourceKey);
        UUID reversalLedgerId = UUID.nameUUIDFromBytes(("EDU360_C8_REVERSAL_V1:" + tenantId + ":"
                + sourceType + ":" + sourceId + ":" + referenceId)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String legacyReversalNarrative = "C12_SOURCE_REVERSAL:" + sourceKey + ":REFERENCE:" + referenceId;
        String reversalNarrative = "LIBRARY_FINE".equals(sourceType)
                ? "Library fine waiver reversal" : "Transport charge cancellation reversal";
        String sourceLabel = "LIBRARY_FINE".equals(sourceType) ? "library fine" : "transport charge";
        jdbc.getJdbcTemplate().execute("SELECT pg_advisory_xact_lock(hashtextextended('" + tenantId
                + ":" + reversalLedgerId + "', 0))");

        Map<String,Object> source = jdbc.query("""
            SELECT le.ledger_entry_id,le.institution_id,le.student_fee_account_id,le.academic_session_id,
                   le.amount,le.currency_code,le.fee_head_id,le.student_installment_id,le.direction,
                   si.status AS installment_status,COALESCE(invoice.paid_amount,0) AS paid_amount
              FROM app.ledger_entry le
              JOIN app.student_installment si ON si.tenant_id=le.tenant_id
                AND si.student_installment_id=le.student_installment_id
              LEFT JOIN app.v_fee_invoice invoice ON invoice.tenant_id=si.tenant_id
                AND invoice.student_installment_id=si.student_installment_id
             WHERE le.tenant_id=:tenantId AND le.entry_type='CHARGE'
               AND (le.student_installment_id=:installmentId OR le.narrative=:narrative)
             ORDER BY le.created_at LIMIT 1 FOR UPDATE OF le,si
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("installmentId", sourceInstallmentId).addValue("narrative", sourceNarrative), rs -> {
                if (!rs.next()) return null;
                // Map.of allows at most 10 pairs and this row has 11 fields, so build it from entries.
                return Map.<String,Object>ofEntries(
                        Map.entry("ledgerId", rs.getObject("ledger_entry_id", UUID.class)),
                        Map.entry("institutionId", rs.getObject("institution_id", UUID.class)),
                        Map.entry("accountId", rs.getObject("student_fee_account_id", UUID.class)),
                        Map.entry("sessionId", rs.getObject("academic_session_id", UUID.class)),
                        Map.entry("amount", rs.getBigDecimal("amount")),
                        Map.entry("currency", rs.getString("currency_code")),
                        Map.entry("feeHeadId", rs.getObject("fee_head_id", UUID.class)),
                        Map.entry("installmentId", rs.getObject("student_installment_id", UUID.class)),
                        Map.entry("direction", rs.getString("direction")),
                        Map.entry("installmentStatus", rs.getString("installment_status")),
                        Map.entry("paidAmount", rs.getBigDecimal("paid_amount")));
            });
        if (source == null) return false;

        Map<String,Object> prior = jdbc.query("""
            SELECT ledger_entry_id,narrative FROM app.ledger_entry
             WHERE tenant_id=:tenantId AND entry_type='REVERSAL' AND reverses_entry_id=:sourceLedgerId
             FOR UPDATE
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("sourceLedgerId", source.get("ledgerId")),
                rs -> rs.next() ? Map.of("ledgerId", rs.getObject("ledger_entry_id",UUID.class),
                        "narrative", rs.getString("narrative")) : null);
        if (prior != null) {
            if (reversalLedgerId.equals(prior.get("ledgerId")) || legacyReversalNarrative.equals(prior.get("narrative"))) {
                if ("UNPAID".equals(source.get("installmentStatus"))) {
                    cancelUnpaidSourceInstallment(tenantId,source.get("installmentId"),actorUserId);
                    audit.record(AuditEventType.EDIT,null,actorUserId.toString(),tenantId.toString(),
                            "An existing C8 reversal for the linked " + sourceLabel + " was reconciled by cancelling the unpaid installment. Next: review the fee account. Contact the institution Accounts office if the balance is unexpected.");
                } else if (!"CANCELLED".equals(source.get("installmentStatus"))
                        || ((java.math.BigDecimal)source.get("paidAmount")).signum() > 0) {
                    throw new BusinessRuleViolationException("FEE_SOURCE_ALREADY_SETTLED",
                            "An earlier C8 reversal exists but the source installment is paid. Next: ask Finance to review the existing reversal and approve the refund or account-credit treatment. Contact the institution Accounts office.");
                }
                return true;
            }
            throw new BusinessRuleViolationException("FEE_SOURCE_ALREADY_REVERSED",
                    "The original C8 charge already has a different reversal. Next: review the existing ledger reversal and do not retry this request. Contact the institution Accounts office.");
        }

        if (!"UNPAID".equals(source.get("installmentStatus"))
                || ((java.math.BigDecimal)source.get("paidAmount")).signum() > 0) {
            throw new BusinessRuleViolationException("FEE_SOURCE_ALREADY_SETTLED",
                    "The C8 reversal credit was not posted because the linked installment is paid, partially paid or cancelled. Next: ask Finance to approve a refund or account-credit process before cancelling this source charge. Contact the institution Accounts office.");
        }

        LocalDate postingDate = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        Boolean periodLocked = jdbc.getJdbcTemplate().queryForObject(
                "SELECT app.is_period_locked(?,?,?)", Boolean.class, tenantId, source.get("institutionId"), postingDate);
        if (Boolean.TRUE.equals(periodLocked)) {
            throw new BusinessRuleViolationException("FEE_REVERSAL_PERIOD_LOCKED",
                    "The C8 reversal credit was not posted because the accounting period is locked. Next: request the approved period unlock and retry. Contact the institution Accounts office.");
        }
        short financialYear = (short) (postingDate.getMonthValue() >= 4 ? postingDate.getYear() : postingDate.getYear() - 1);
        String reverseDirection = "DEBIT".equals(source.get("direction")) ? "CREDIT" : "DEBIT";
        jdbc.update("""
            INSERT INTO app.ledger_entry
              (tenant_id,ledger_entry_id,institution_id,student_fee_account_id,academic_session_id,
               financial_year,posting_date,entry_type,direction,amount,currency_code,fee_head_id,
               student_installment_id,reverses_entry_id,narrative,created_by,updated_by)
            VALUES (:tenantId,:ledgerId,:institutionId,:accountId,:sessionId,:financialYear,
                    :postingDate,'REVERSAL',:direction,:amount,:currency,:feeHeadId,
                    :installmentId,:sourceLedgerId,:narrative,:actorId,:actorId)
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                .addValue("ledgerId", reversalLedgerId).addValue("institutionId", source.get("institutionId"))
                .addValue("accountId", source.get("accountId")).addValue("sessionId", source.get("sessionId"))
                .addValue("financialYear", financialYear).addValue("postingDate", postingDate)
                .addValue("direction", reverseDirection).addValue("amount", source.get("amount"))
                .addValue("currency", source.get("currency")).addValue("feeHeadId", source.get("feeHeadId"))
                .addValue("installmentId", source.get("installmentId"))
                .addValue("sourceLedgerId", source.get("ledgerId")).addValue("narrative", reversalNarrative)
                .addValue("actorId", actorUserId));
        cancelUnpaidSourceInstallment(tenantId,source.get("installmentId"),actorUserId);
        audit.record(AuditEventType.CREATE, null, actorUserId.toString(), tenantId.toString(),
                "A C8 reversal credit was posted for the linked " + sourceLabel + " and the unpaid installment was cancelled. Why: the source charge was approved for waiver or cancellation. Next: review the fee account. Contact the institution Accounts office if the balance is unexpected.");
        return true;
    }

    private void cancelUnpaidSourceInstallment(UUID tenantId,Object installmentId,UUID actorUserId) {
        int cancelled=jdbc.update("""
            UPDATE app.student_installment
               SET status='CANCELLED',updated_by=:actorId
             WHERE tenant_id=:tenantId AND student_installment_id=:installmentId AND status='UNPAID'
            """,new MapSqlParameterSource().addValue("tenantId",tenantId)
                    .addValue("installmentId",installmentId).addValue("actorId",actorUserId));
        if(cancelled!=1) {
            throw new BusinessRuleViolationException("FEE_INSTALLMENT_CANCEL_FAILED",
                    "The C8 reversal credit was not completed because the linked installment could not be cancelled. Next: review the installment and retry after resolving its status. Contact the institution Accounts office.");
        }
    }

    /** The fee installment that a charge from another module created, and its status now. */
    public record ExtraChargeInstallment(UUID installmentId, String status) {}

    /**
     * Finds the fee installments that {@link #postExtraCharge} created for these source records. A source without
     * a charge is left out of the answer. Read only, and not transactional so that a caller inside a savepoint
     * can recover from a failure.
     */
    public Map<UUID, ExtraChargeInstallment> findExtraChargeInstallments(UUID tenantId, String sourceType,
            java.util.Collection<UUID> sourceIds) {
        Map<UUID, ExtraChargeInstallment> found = new java.util.HashMap<>();
        if (sourceIds.isEmpty()) return found;
        Map<UUID, UUID> sourceByInstallment = new java.util.HashMap<>();
        for (UUID sourceId : sourceIds) {
            sourceByInstallment.put(extraChargeInstallmentId(tenantId, sourceType + ":" + sourceId), sourceId);
        }
        jdbc.query("""
            SELECT student_installment_id, status FROM app.student_installment
             WHERE tenant_id=:tenantId AND student_installment_id IN (:installmentIds)
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("installmentIds", sourceByInstallment.keySet()),
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                    UUID installmentId = rs.getObject("student_installment_id", UUID.class);
                    found.put(sourceByInstallment.get(installmentId),
                            new ExtraChargeInstallment(installmentId, rs.getString("status")));
                });
        // Charges posted before the installment id was derived from the source carry the source in the narrative.
        Map<String, UUID> sourceByNarrative = new java.util.HashMap<>();
        for (UUID sourceId : sourceIds) {
            if (!found.containsKey(sourceId)) {
                sourceByNarrative.put("C16_EXTRA_CHARGE:" + sourceType + ":" + sourceId, sourceId);
            }
        }
        if (!sourceByNarrative.isEmpty()) {
            jdbc.query("""
                SELECT le.narrative, si.student_installment_id, si.status
                  FROM app.ledger_entry le
                  JOIN app.student_installment si ON si.tenant_id=le.tenant_id
                    AND si.student_installment_id=le.student_installment_id
                 WHERE le.tenant_id=:tenantId AND le.entry_type='CHARGE' AND le.narrative IN (:narratives)
                """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                        .addValue("narratives", sourceByNarrative.keySet()),
                    (org.springframework.jdbc.core.RowCallbackHandler) rs ->
                            found.put(sourceByNarrative.get(rs.getString("narrative")),
                                    new ExtraChargeInstallment(rs.getObject("student_installment_id", UUID.class),
                                            rs.getString("status"))));
        }
        return found;
    }

    /** One fixed installment id per source record, so the same charge can never be posted twice. */
    static UUID extraChargeInstallmentId(UUID tenantId, String sourceKey) {
        return UUID.nameUUIDFromBytes(("EDU360_C16_EXTRA_CHARGE_V1:" + tenantId + ":" + sourceKey)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private boolean isUuid(String value) {
        try { UUID.fromString(value); return true; }
        catch (RuntimeException ex) { return false; }
    }

    public record FeeAssignmentRequest(List<UUID> enrollmentIds) {}
}
