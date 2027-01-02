package com.edu360.api.approval;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.edu360.api.approval.dto.ApprovalSummaryDto.FeeInstalment;
import com.edu360.api.approval.dto.ApprovalSummaryDto.FeeItem;
import com.edu360.api.approval.dto.ApprovalSummaryDto.FeeStructureDetail;

/**
 * WHAT: what an approver must see before approving a fee structure (action FEE_STRUCTURE_APPROVE):
 * the class or program, the year, every fee item, the total and each instalment with its due date.
 *
 * WHY (BUG-05): the request used to show only "Fee Structure", so a Principal approved charges
 * without seeing them. Callers check who may read the request before using this class.
 */
final class FeeStructureApprovalReader {

    static final String SUBJECT_TYPE = "FEE_STRUCTURE";

    /** A structure is for a class, a program year or a semester; exactly one is set. */
    private static final String APPLIES_TO =
            "COALESCE(sc.class_name, NULLIF(CONCAT_WS(' · ', pr.program_name, py.label, sem.label), ''))";

    private static final String FROM = """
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
             WHERE fs.tenant_id=? AND fs.fee_structure_id=?
            """;

    static final String DISPLAY_SQL = """
            SELECT CONCAT_WS(' · ', 'Fees', %s, ac.session_label,
                     (SELECT '₹' || to_char(SUM(l.amount), 'FM99,99,99,99,990.00') FROM app.fee_structure_line l
                       WHERE l.tenant_id=fs.tenant_id AND l.fee_structure_id=fs.fee_structure_id),
                     (SELECT CONCAT(COUNT(*), CASE WHEN COUNT(*)=1 THEN ' instalment' ELSE ' instalments' END)
                        FROM app.fee_structure_installment i
                       WHERE i.tenant_id=fs.tenant_id AND i.fee_structure_id=fs.fee_structure_id))
            """.formatted(APPLIES_TO) + FROM;

    static final String HEADER_SQL = """
            SELECT %s AS applies_to, fs.class_id IS NULL AS college, ac.session_label,
                   (SELECT SUM(l.amount) FROM app.fee_structure_line l
                     WHERE l.tenant_id=fs.tenant_id AND l.fee_structure_id=fs.fee_structure_id) AS total_amount
            """.formatted(APPLIES_TO) + FROM;

    static final String ITEMS_SQL = """
            SELECT h.fee_head_name, l.amount
              FROM app.fee_structure_line l
              JOIN app.fee_head h ON h.tenant_id=l.tenant_id AND h.fee_head_id=l.fee_head_id
             WHERE l.tenant_id=? AND l.fee_structure_id=?
             ORDER BY h.fee_head_name
            """;

    static final String INSTALMENTS_SQL = """
            SELECT installment_no, due_date, amount
              FROM app.fee_structure_installment
             WHERE tenant_id=? AND fee_structure_id=?
             ORDER BY installment_no
            """;

    private FeeStructureApprovalReader() {}

    /** One line for the list and the title, or null when the structure is gone. */
    static String display(JdbcTemplate jdbc, UUID tenantId, UUID feeStructureId) {
        return jdbc.query(DISPLAY_SQL, (rs, n) -> rs.getString(1), tenantId, feeStructureId)
                .stream().findFirst().orElse(null);
    }

    /** The full charges, or null when they cannot all be shown; the screen then blocks approving. */
    static FeeStructureDetail detail(JdbcTemplate jdbc, UUID tenantId, UUID feeStructureId) {
        List<FeeItem> items = jdbc.query(ITEMS_SQL,
                (rs, n) -> new FeeItem(rs.getString("fee_head_name"), rs.getBigDecimal("amount")),
                tenantId, feeStructureId);
        List<FeeInstalment> instalments = jdbc.query(INSTALMENTS_SQL,
                (rs, n) -> new FeeInstalment(rs.getInt("installment_no"),
                        rs.getObject("due_date", LocalDate.class), rs.getBigDecimal("amount")),
                tenantId, feeStructureId);
        if (items.isEmpty() || instalments.isEmpty()) return null;
        return jdbc.query(HEADER_SQL,
                (rs, n) -> new FeeStructureDetail(rs.getString("applies_to"), rs.getBoolean("college"),
                        rs.getString("session_label"), rs.getBigDecimal("total_amount"), items, instalments),
                tenantId, feeStructureId).stream().findFirst().orElse(null);
    }
}
