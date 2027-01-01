package com.edu360.api.finance;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issued fee receipts: find them, open one again, save it as a PDF. A receipt is never changed here.
 *
 * <p>RECEIPT_DOWNLOAD (D2 action 105) is the right for this. LEDGER_VIEW and FEE_VIEW_OWN are accepted too, because the
 * Principal, Management and others opened receipts with them before and must not lose that.
 */
@Service
@RequiredArgsConstructor
public class FeeReceiptService {
    private static final String[] STAFF = {"RECEIPT_DOWNLOAD", "LEDGER_VIEW"};
    private static final String[] FAMILY = {"RECEIPT_DOWNLOAD", "FEE_VIEW_OWN"};
    /** The list shows the newest receipts; the screen asks for a narrower search when there are more. */
    static final int LIST_LIMIT = 200;

    private static final String LIST = """
            SELECT r.payment_id AS "paymentId", r.receipt_label AS "receiptLabel", r.status, r.amount,
                   r.financial_year AS "financialYear", COALESCE(p.paid_at, r.issued_at) AS "paidAt",
                   COALESCE(go.provider, p.method) AS "paymentMethod",
                   sfa.student_fee_account_id AS "studentFeeAccountId",
                   sp.full_name AS "studentName", sp.student_code AS "studentCode"
              FROM app.receipt r
              JOIN app.payment p ON p.tenant_id=r.tenant_id AND p.payment_id=r.payment_id
              JOIN app.student_fee_account sfa
                ON sfa.tenant_id=p.tenant_id AND sfa.student_fee_account_id=p.student_fee_account_id
              JOIN app.student_profile sp
                ON sp.tenant_id=sfa.tenant_id AND sp.student_profile_id=sfa.student_profile_id
              LEFT JOIN LATERAL (SELECT g.provider FROM app.gateway_order g
                                  WHERE g.tenant_id=p.tenant_id AND g.payment_id=p.payment_id
                                  ORDER BY g.created_at DESC LIMIT 1) go ON true
             WHERE r.tenant_id=:tenantId
            """;
    private static final String NEWEST_FIRST = " ORDER BY r.issued_at DESC, r.financial_year DESC, r.receipt_number DESC LIMIT " + LIST_LIMIT;

    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;

    /** Staff: the receipts of one institution. Dates are the days in India on which the receipts were issued. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listInstitutionReceipts(UUID tenantId, TenantPrincipal actor, UUID institutionId,
            String q, LocalDate from, LocalDate to) {
        FeeAccountAccess.authorizeStaff(permissions, actor, tenantId, institutionId, STAFF);
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("The first date must be before the last date.");
        }
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("tenantId", tenantId)
                .addValue("institutionId", institutionId).addValue("term", FeeReadService.likeTerm(q));
        String sql = LIST + """
               AND r.institution_id=:institutionId
               AND (sp.full_name ILIKE :term OR sp.student_code ILIKE :term OR sp.admission_id ILIKE :term
                    OR r.receipt_label ILIKE :term)
            """;
        if (from != null) {
            sql += " AND r.issued_at >= CAST(:fromDay AS date)::timestamp AT TIME ZONE 'Asia/Kolkata'";
            params.addValue("fromDay", from.toString());
        }
        if (to != null) {
            sql += " AND r.issued_at < CAST(:dayAfter AS date)::timestamp AT TIME ZONE 'Asia/Kolkata'";
            params.addValue("dayAfter", to.plusDays(1).toString());
        }
        return jdbc.queryForList(sql + NEWEST_FIRST, params);
    }

    /** Student or primary parent: the receipts of their own fee accounts. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listMyReceipts(UUID tenantId, TenantPrincipal actor) {
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        FeeAccountAccess.authorizeAny(permissions, principal, permissions.ownScope(principal), FAMILY);
        return jdbc.queryForList(LIST + " AND " + FeeAccountAccess.OWN_STUDENT + NEWEST_FIRST,
                new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("actorId", actor.userAccountId()));
    }

    /** One issued receipt. A cancelled receipt is not found here, so it can never be printed as a valid one. */
    @Transactional(readOnly = true)
    public Map<String, Object> getReceipt(UUID tenantId, TenantPrincipal actor, UUID paymentId) {
        Map<String, Object> receipt = jdbc.query("""
            SELECT r.receipt_label AS "receiptLabel", r.amount,
                   p.payment_id AS "paymentId", p.method,
                   p.paid_at AS "paidAt", sfa.student_profile_id AS "studentProfileId",
                   sp.full_name AS "studentName", sp.student_code AS "studentCode", i.institution_id AS "institutionId",
                   i.institution_name AS "institutionName",
                   COALESCE(go.provider, p.method) AS "paymentMethod"
              FROM app.receipt r
              JOIN app.payment p
                ON p.tenant_id=r.tenant_id AND p.payment_id=r.payment_id
              JOIN app.student_fee_account sfa
                ON sfa.tenant_id=p.tenant_id AND sfa.student_fee_account_id=p.student_fee_account_id
              JOIN app.student_profile sp
                ON sp.tenant_id=sfa.tenant_id AND sp.student_profile_id=sfa.student_profile_id
              JOIN app.institution i
                ON i.tenant_id=r.tenant_id AND i.institution_id=r.institution_id
              LEFT JOIN app.gateway_order go
                ON go.tenant_id=p.tenant_id AND go.payment_id=p.payment_id
             WHERE r.tenant_id=:tenantId AND r.payment_id=:paymentId
               AND r.status='ISSUED' AND p.status='PAID'
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("paymentId", paymentId), rs -> {
                if (!rs.next()) return null;
                Map<String, Object> row = new HashMap<>();
                row.put("receiptLabel", rs.getString("receiptLabel"));
                row.put("paymentId", rs.getObject("paymentId", UUID.class));
                row.put("studentProfileId", rs.getObject("studentProfileId", UUID.class));
                row.put("studentName", rs.getString("studentName"));
                row.put("studentCode", rs.getString("studentCode"));
                row.put("institutionId", rs.getObject("institutionId", UUID.class));
                row.put("institutionName", rs.getString("institutionName"));
                row.put("paidAt", rs.getTimestamp("paidAt").toInstant().toString());
                row.put("paymentMethod", rs.getString("paymentMethod"));
                row.put("amount", rs.getBigDecimal("amount"));
                row.put("currency", "INR");
                return row;
            });
        if (receipt == null) throw new ResourceNotFoundException("Issued receipt not found for this payment.");
        FeeAccountAccess.authorize(jdbc, permissions, actor, tenantId, (UUID) receipt.remove("institutionId"),
                (UUID) receipt.remove("studentProfileId"), FAMILY, STAFF);
        receipt.put("allocations", jdbc.queryForList("""
            SELECT si.installment_no AS "installmentNumber", si.due_date AS "dueDate",
                   pa.allocated_amount AS amount,
                   EXISTS (SELECT 1 FROM app.ledger_entry le
                            WHERE le.tenant_id=si.tenant_id AND le.student_installment_id=si.student_installment_id
                              AND le.entry_type='CHARGE' AND 
            """ + FeeReadService.LIBRARY_CHARGE + """
                   ) AS "libraryFine"
              FROM app.payment_allocation pa
              JOIN app.student_installment si
                ON si.tenant_id=pa.tenant_id AND si.student_installment_id=pa.student_installment_id
             WHERE pa.tenant_id=:tenantId AND pa.payment_id=:paymentId
             ORDER BY si.due_date, si.installment_no
            """, Map.of("tenantId", tenantId, "paymentId", paymentId)));
        return receipt;
    }

    /** The same receipt as an A4 PDF. */
    @Transactional(readOnly = true)
    public ReceiptFile getReceiptPdf(UUID tenantId, TenantPrincipal actor, UUID paymentId) {
        Map<String, Object> receipt = getReceipt(tenantId, actor, paymentId);
        String number = String.valueOf(receipt.get("receiptLabel")).replaceAll("[^A-Za-z0-9]+", "-");
        return new ReceiptFile("receipt-" + number + ".pdf", FeeReceiptPdf.render(receipt));
    }

    public record ReceiptFile(String fileName, byte[] content) {}
}
