package com.edu360.api.finance;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FeeReadService {
    /** SQL: ledger line le is the charge of a library fine. */
    static final String LIBRARY_CHARGE =
            "(le.narrative='Library fine charge' OR le.narrative LIKE 'C16_EXTRA_CHARGE:LIBRARY_FINE:%')";
    /** SQL: the payment whose issued receipt covers invoice v, or null. */
    private static final String RECEIPT_OF_INVOICE = """
                   (SELECT r.payment_id FROM app.payment_allocation pa
                      JOIN app.receipt r ON r.tenant_id=pa.tenant_id AND r.payment_id=pa.payment_id AND r.status='ISSUED'
                     WHERE pa.tenant_id=v.tenant_id AND pa.student_installment_id=v.invoice_id
                     ORDER BY r.issued_at DESC LIMIT 1) AS "receiptPaymentId"
            """;
    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;

    public FeeReadService(NamedParameterJdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listFeeHeads(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        authorize(actor, tenantId, institutionId);
        String sql = """
            SELECT fee_head_id AS "feeHeadId", fee_head_code AS "code",
                   fee_head_name AS "name", category, status, row_version AS "rowVersion"
              FROM app.fee_head
             WHERE tenant_id=:tenantId
             ORDER BY fee_head_code
            """;
        return jdbc.queryForList(sql, new MapSqlParameterSource("tenantId", tenantId));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getFeeHead(UUID tenantId, TenantPrincipal actor, UUID institutionId, UUID feeHeadId) {
        authorize(actor, tenantId, institutionId);
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT fee_head_id AS "feeHeadId", fee_head_code AS "code",
                   fee_head_name AS "name", category, status, row_version AS "rowVersion"
              FROM app.fee_head
             WHERE tenant_id=:tenantId AND fee_head_id=:feeHeadId
            """, Map.of("tenantId", tenantId, "feeHeadId", feeHeadId));
        if (rows.isEmpty()) throw new ResourceNotFoundException("Fee head not found.");
        return rows.get(0);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listFeeStructures(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()),
                "FEE_STRUCTURE_CREATE", RbacScope.institution(institutionId), RbacTarget.NONE);
        String sql = """
            SELECT fs.fee_structure_id AS "feeStructureId", fs.institution_id AS "institutionId",
                   fs.academic_session_id AS "academicSessionId", ac.session_label AS "academicYearName",
                   fs.program_year_id AS "programYearId", fs.class_id AS "classId", fs.semester_id AS "semesterId",
                   sc.class_name AS "className", pr.program_name AS "programName",
                   py.label AS "programYearName", sem.label AS "semesterName",
                   fp.policy_name AS "feePolicyName", fs.fee_policy_id AS "feePolicyId",
                   fs.version_no AS "versionNo", fs.status,
                   fs.applies_from_date AS "appliesFromDate", fs.row_version AS "rowVersion",
                   COALESCE(lines.total_amount, 0) AS "totalAmount",
                   COALESCE(inst.installment_count, 0) AS "installmentCount"
              FROM app.fee_structure fs
              LEFT JOIN app.academic_session ac
                ON ac.tenant_id=fs.tenant_id AND ac.academic_session_id=fs.academic_session_id
              LEFT JOIN app.school_class sc
                ON sc.tenant_id=fs.tenant_id AND sc.class_id=fs.class_id
              LEFT JOIN app.semester sem
                ON sem.tenant_id=fs.tenant_id AND sem.semester_id=fs.semester_id
              LEFT JOIN app.program_year py
                ON py.tenant_id=fs.tenant_id AND py.program_year_id=COALESCE(fs.program_year_id, sem.program_year_id)
              LEFT JOIN app.program pr
                ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
              LEFT JOIN app.fee_policy fp
                ON fp.tenant_id=fs.tenant_id AND fp.fee_policy_id=fs.fee_policy_id
              LEFT JOIN LATERAL (
                SELECT SUM(l.amount) AS total_amount FROM app.fee_structure_line l
                 WHERE l.tenant_id=fs.tenant_id AND l.fee_structure_id=fs.fee_structure_id
              ) lines ON true
              LEFT JOIN LATERAL (
                SELECT COUNT(*) AS installment_count FROM app.fee_structure_installment i
                 WHERE i.tenant_id=fs.tenant_id AND i.fee_structure_id=fs.fee_structure_id
              ) inst ON true
             WHERE fs.tenant_id=:tenantId
            """ + (institutionId != null ? "   AND fs.institution_id=:institutionId\n" : "") + """
             ORDER BY fs.institution_id, fs.created_at DESC, fs.version_no DESC
            """;
        MapSqlParameterSource params = new MapSqlParameterSource("tenantId", tenantId);
        if (institutionId != null) params.addValue("institutionId", institutionId);
        return jdbc.queryForList(sql, params);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getStudentLedger(UUID tenantId, TenantPrincipal actor, UUID accountId) {
        Map<String, Object> account = jdbc.query("""
            SELECT sfa.student_fee_account_id, sp.institution_id, sfa.student_profile_id, sfa.status,
                   sp.full_name, sp.student_code, i.institution_name
              FROM app.student_fee_account sfa
              JOIN app.student_profile sp
                ON sp.tenant_id=sfa.tenant_id AND sp.student_profile_id=sfa.student_profile_id
              LEFT JOIN app.institution i
                ON i.tenant_id=sp.tenant_id AND i.institution_id=sp.institution_id
             WHERE sfa.tenant_id=:tenantId AND sfa.student_fee_account_id=:accountId
            """, Map.of("tenantId", tenantId, "accountId", accountId), rs -> {
                if (!rs.next()) return null;
                Map<String, Object> row = new java.util.HashMap<>();
                row.put("accountId", rs.getObject("student_fee_account_id", UUID.class));
                row.put("institutionId", rs.getObject("institution_id", UUID.class));
                row.put("studentProfileId", rs.getObject("student_profile_id", UUID.class));
                row.put("status", rs.getString("status"));
                row.put("studentName", rs.getString("full_name"));
                row.put("studentCode", rs.getString("student_code"));
                row.put("institutionName", rs.getString("institution_name"));
                return row;
            });
        if (account == null) throw new ResourceNotFoundException("Student fee account not found.");
        UUID studentProfileId = (UUID) account.get("studentProfileId");
        authorizeFeeAccount(actor, tenantId, (UUID) account.get("institutionId"), studentProfileId);

        // The lines of one posting share their time, so instalment and fee item decide their order. The running balance
        // uses the same order, or it would not match the lines.
        List<Map<String, Object>> entries = jdbc.queryForList("""
            SELECT le.ledger_entry_id AS "ledgerEntryId", le.posting_date AS "postingDate",
                   le.entry_type AS "entryType", le.direction, le.amount, le.currency_code AS "currencyCode",
                   le.fee_head_id AS "feeHeadId", le.student_installment_id AS "studentInstallmentId",
                   le.payment_id AS "paymentId", le.narrative, le.created_at AS "createdAt",
                   fh.fee_head_name AS "feeItemName", si.installment_no AS "installmentNumber",
                   r.receipt_label AS "receiptLabel", r.status AS "receiptStatus",
                   reversed.entry_type AS "reversedEntryType",
                   (le.entry_type='CHARGE' AND 
            """ + LIBRARY_CHARGE + """
                   ) AS "libraryFine",
                   SUM(CASE WHEN le.direction='DEBIT' THEN le.amount ELSE -le.amount END)
                       OVER (ORDER BY le.posting_date, le.created_at, si.installment_no NULLS LAST, fh.fee_head_code, le.ledger_entry_id
                             ROWS UNBOUNDED PRECEDING) AS "runningBalance"
              FROM app.ledger_entry le
              LEFT JOIN app.fee_head fh ON fh.tenant_id=le.tenant_id AND fh.fee_head_id=le.fee_head_id
              LEFT JOIN app.student_installment si
                ON si.tenant_id=le.tenant_id AND si.student_installment_id=le.student_installment_id
              LEFT JOIN app.ledger_entry reversed
                ON reversed.tenant_id=le.tenant_id AND reversed.ledger_entry_id=le.reverses_entry_id
              LEFT JOIN LATERAL (SELECT x.receipt_label, x.status FROM app.receipt x
                                  WHERE x.tenant_id=le.tenant_id AND x.payment_id=le.payment_id
                                  ORDER BY (x.status='ISSUED') DESC, x.issued_at DESC LIMIT 1) r ON true
             WHERE le.tenant_id=:tenantId AND le.student_fee_account_id=:accountId
             ORDER BY le.posting_date, le.created_at, si.installment_no NULLS LAST, fh.fee_head_code, le.ledger_entry_id
            """, Map.of("tenantId", tenantId, "accountId", accountId));
        Map<String, Object> balance = jdbc.query("""
            SELECT b.signed_balance, b.credit_balance,
                   COALESCE((SELECT SUM(v.outstanding_amount) FROM app.v_fee_invoice v
                              WHERE v.tenant_id=b.tenant_id AND v.student_fee_account_id=b.student_fee_account_id), 0) AS still_to_pay,
                   COALESCE((SELECT SUM(v.outstanding_amount) FROM app.v_fee_invoice v
                              WHERE v.tenant_id=b.tenant_id AND v.student_fee_account_id=b.student_fee_account_id
                                AND v.status='OVERDUE'), 0) AS overdue,
                   EXISTS (SELECT 1 FROM app.student_installment si
                            WHERE si.tenant_id=b.tenant_id AND si.student_fee_account_id=b.student_fee_account_id
                              AND NOT EXISTS (SELECT 1 FROM app.ledger_entry le
                                               WHERE le.tenant_id=si.tenant_id AND le.entry_type='CHARGE'
                                                 AND le.student_installment_id=si.student_installment_id)) AS older_fees
              FROM app.v_student_fee_balance b
             WHERE b.tenant_id=:tenantId AND b.student_fee_account_id=:accountId
            """, Map.of("tenantId", tenantId, "accountId", accountId), rs -> {
                if (!rs.next()) return Map.of("signedBalance", 0, "creditBalance", 0, "stillToPay", 0, "overdue", 0, "olderFeesNotListed", false);
                return Map.of("signedBalance", rs.getBigDecimal("signed_balance"),
                              "creditBalance", rs.getBigDecimal("credit_balance"),
                              "stillToPay", rs.getBigDecimal("still_to_pay"),
                              "overdue", rs.getBigDecimal("overdue"),
                              // UD-41: fees given before 29 Dec 2026 have no charge lines.
                              "olderFeesNotListed", rs.getBoolean("older_fees"));
            });
        return Map.of("account", account, "balance", balance, "entries", entries,
                "libraryFines", libraryFines(tenantId, studentProfileId));
    }

    /** Every library fine of the student, also the ones the library collects itself. */
    private List<Map<String, Object>> libraryFines(UUID tenantId, UUID studentProfileId) {
        List<Map<String, Object>> fines = jdbc.queryForList("""
            SELECT f.id AS "fineId", b.title AS "bookTitle", c.due_date AS "bookDueDate", f.amount,
                   f.amount_paid AS "paidAmount", f.waived_amount AS "waivedAmount",
                   f.amount-f.amount_paid-f.waived_amount AS "stillToPay"
              FROM app.library_fine f
              JOIN app.book_circulation c ON c.tenant_id=f.tenant_id AND c.id=f.circulation_id
              LEFT JOIN app.library_catalog b ON b.tenant_id=c.tenant_id AND b.id=c.book_id
             WHERE f.tenant_id=:tenantId AND c.borrower_student_profile_id=:studentProfileId AND f.amount>0
             ORDER BY f.assessed_at DESC, f.id
            """, Map.of("tenantId", tenantId, "studentProfileId", studentProfileId));
        if (fines.isEmpty()) return fines;
        Map<UUID, Map<String, Object>> byInstallment = new java.util.HashMap<>();
        Map<String, Map<String, Object>> byNarrative = new java.util.HashMap<>();
        for (Map<String, Object> fine : fines) {
            fine.put("onFeeAccount", false);
            String source = "LIBRARY_FINE:" + fine.get("fineId");
            byInstallment.put(FeeAssignmentService.extraChargeInstallmentId(tenantId, source), fine);
            byNarrative.put("C16_EXTRA_CHARGE:" + source, fine);
        }
        jdbc.query("""
            SELECT student_installment_id, narrative FROM app.ledger_entry
             WHERE tenant_id=:tenantId AND entry_type='CHARGE'
               AND (student_installment_id IN (:installments) OR narrative IN (:narratives))
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("installments", byInstallment.keySet()).addValue("narratives", byNarrative.keySet()), rs -> {
                Map<String, Object> fine = byInstallment.get(rs.getObject("student_installment_id", UUID.class));
                if (fine == null) fine = byNarrative.get(rs.getString("narrative"));
                if (fine != null) fine.put("onFeeAccount", true);
            });
        return fines;
    }

    /** Staff: find a student who has a fee account, by name or number, also before any fee was charged. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> findFeeAccounts(UUID tenantId, TenantPrincipal actor, UUID institutionId, String q) {
        authorize(actor, tenantId, institutionId);
        return jdbc.queryForList("""
            SELECT sfa.student_fee_account_id AS "accountId", sp.full_name AS "studentName",
                   sp.student_code AS "studentCode",
                   COALESCE((SELECT SUM(v.outstanding_amount) FROM app.v_fee_invoice v
                              WHERE v.tenant_id=sfa.tenant_id
                                AND v.student_fee_account_id=sfa.student_fee_account_id), 0) AS "stillToPay"
              FROM app.student_fee_account sfa
              JOIN app.student_profile sp
                ON sp.tenant_id=sfa.tenant_id AND sp.student_profile_id=sfa.student_profile_id
             WHERE sfa.tenant_id=:tenantId AND sp.institution_id=:institutionId
               AND (sp.full_name ILIKE :term OR sp.student_code ILIKE :term OR sp.admission_id ILIKE :term)
             ORDER BY sp.full_name, sp.student_code
             LIMIT 50
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("institutionId", institutionId).addValue("term", likeTerm(q)));
    }

    /** "contains" pattern for ILIKE. % and _ in the typed text are plain letters. */
    static String likeTerm(String q) {
        String text = q == null ? "" : q.trim();
        return "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listMyFeeAccounts(UUID tenantId, TenantPrincipal actor) {
        List<Map<String, Object>> accounts = jdbc.queryForList("""
            SELECT sfa.student_fee_account_id AS "accountId",
                   sp.student_profile_id AS "studentProfileId",
                   sp.institution_id AS "institutionId",
                   sp.full_name AS "studentName",
                   i.institution_name AS "institutionName"
              FROM app.student_fee_account sfa
              JOIN app.student_profile sp
                ON sp.tenant_id=sfa.tenant_id AND sp.student_profile_id=sfa.student_profile_id
              JOIN app.institution i
                ON i.tenant_id=sp.tenant_id AND i.institution_id=sp.institution_id
             WHERE sfa.tenant_id=:tenantId
               AND sfa.status='ACTIVE'
               AND (
                   sp.user_account_id=:actorId
                   OR EXISTS (
                       SELECT 1
                         FROM app.student_guardian_link sgl
                         JOIN app.guardian_profile gp
                           ON gp.tenant_id=sgl.tenant_id AND gp.guardian_profile_id=sgl.guardian_profile_id
                        WHERE sgl.tenant_id=sfa.tenant_id
                          AND sgl.student_profile_id=sp.student_profile_id
                          AND sgl.status='ACTIVE' AND sgl.is_primary=true
                          AND gp.user_account_id=:actorId
                   )
               )
             ORDER BY sp.full_name
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("actorId", actor.userAccountId()));
        List<Map<String, Object>> result = new java.util.ArrayList<>();
        for (Map<String, Object> account : accounts) {
            UUID institutionId = (UUID) account.get("institutionId");
            RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
            permissions.authorize(principal, "FEE_VIEW_OWN", permissions.ownScope(principal), RbacTarget.NONE);
            Map<String, Object> safe = new java.util.HashMap<>(account);
            safe.remove("studentProfileId");
            safe.remove("institutionId");
            result.add(safe);
        }
        return result;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listInvoices(UUID tenantId, TenantPrincipal actor, UUID accountId) {
        Map<String, Object> account = jdbc.query("""
            SELECT sp.institution_id, sp.student_profile_id
              FROM app.student_fee_account sfa
              JOIN app.student_profile sp
                ON sp.tenant_id=sfa.tenant_id AND sp.student_profile_id=sfa.student_profile_id
             WHERE sfa.tenant_id=:tenantId AND sfa.student_fee_account_id=:accountId
            """, Map.of("tenantId", tenantId, "accountId", accountId), rs ->
                rs.next() ? Map.of("institutionId", rs.getObject("institution_id", UUID.class),
                        "studentProfileId", rs.getObject("student_profile_id", UUID.class)) : null);
        if (account == null) throw new ResourceNotFoundException("Student fee account not found.");
        authorizeFeeAccount(actor, tenantId, (UUID) account.get("institutionId"), (UUID) account.get("studentProfileId"));
        return jdbc.queryForList("""
            SELECT invoice_id AS "invoiceId", student_profile_id AS "studentProfileId",
                   installment_no AS "installmentNumber", due_date AS "dueDate",
                   base_amount AS "baseAmount", concession_amount AS "concessionAmount",
                   scholarship_amount AS "scholarshipAmount", late_fee_amount AS "lateFeeAmount",
                   late_fee_waiver_amount AS "lateFeeWaiverAmount",
                   paid_amount AS "paidAmount", net_due AS "netDue",
                   outstanding_amount AS "outstandingAmount", status, late_fee_waiver_amount AS "lateFeeWaiverAmount",
                   EXISTS (SELECT 1 FROM app.ledger_entry le
                            WHERE le.tenant_id=v.tenant_id AND le.student_installment_id=v.invoice_id
                              AND le.entry_type='CHARGE' AND 
            """ + LIBRARY_CHARGE + """
                   ) AS "libraryFine",
            """ + RECEIPT_OF_INVOICE + """
              FROM app.v_fee_invoice v
             WHERE tenant_id=:tenantId AND student_fee_account_id=:accountId
             ORDER BY due_date, installment_no
            """, Map.of("tenantId", tenantId, "accountId", accountId));
    }

    /** Staff list of installment invoices for one institution (LEDGER_VIEW). At most 500 rows, oldest due date first. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listInstitutionInvoices(UUID tenantId, TenantPrincipal actor,
            UUID institutionId, String q) {
        authorize(actor, tenantId, institutionId);
        String term = q == null ? "" : q.trim();
        return jdbc.queryForList("""
            SELECT v.invoice_id AS "invoiceId", v.student_fee_account_id AS "studentFeeAccountId",
                   sp.full_name AS "studentName", sp.student_code AS "studentCode",
                   v.installment_no AS "installmentNumber", v.due_date AS "dueDate",
                   v.base_amount AS "baseAmount", v.concession_amount AS "concessionAmount",
                   v.scholarship_amount AS "scholarshipAmount", v.late_fee_amount AS "lateFeeAmount",
                   v.late_fee_waiver_amount AS "lateFeeWaiverAmount",
                   v.paid_amount AS "paidAmount", v.net_due AS "netDue",
                   v.outstanding_amount AS "outstandingAmount", v.status,
                   EXISTS (SELECT 1 FROM app.ledger_entry le
                            WHERE le.tenant_id=v.tenant_id AND le.student_installment_id=v.invoice_id
                              AND le.entry_type='CHARGE' AND 
            """ + LIBRARY_CHARGE + """
                   ) AS "libraryFine",
            """ + RECEIPT_OF_INVOICE + """
              FROM app.v_fee_invoice v
              JOIN app.student_profile sp
                ON sp.tenant_id=v.tenant_id AND sp.student_profile_id=v.student_profile_id
             WHERE v.tenant_id=:tenantId AND v.institution_id=:institutionId
               AND (:term='' OR sp.full_name ILIKE '%' || :term || '%' OR sp.student_code ILIKE '%' || :term || '%'
                    OR sp.admission_id ILIKE '%' || :term || '%')
             ORDER BY v.due_date, sp.full_name, v.installment_no
             LIMIT 500
            """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                    .addValue("institutionId", institutionId).addValue("term", term));
    }

    private void authorizeFeeAccount(TenantPrincipal actor, UUID tenantId,
            UUID institutionId, UUID studentProfileId) {
        FeeAccountAccess.authorize(jdbc, permissions, actor, tenantId, institutionId, studentProfileId,
                new String[] {"FEE_VIEW_OWN"}, new String[] {"LEDGER_VIEW"});
    }

    private void authorize(TenantPrincipal actor, UUID tenantId, UUID institutionId) {
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()),
                "LEDGER_VIEW", institutionId == null ? RbacScope.tenant() : RbacScope.institution(institutionId),
                RbacTarget.NONE);
    }
}
