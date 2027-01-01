package com.edu360.api.finance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * What a scholarship can take off the fees of a student: the billed fees, the unpaid instalments and the split.
 *
 * The screen (preview) and the final approval both use {@link #plan}, so the approver sees the same calculation that
 * is posted. Rules (UD-61):
 * <ul>
 *   <li>Only the instalments of the class fees count. Library fines and bus seat charges are left out: they can be
 *       waived or cancelled later as a whole.</li>
 *   <li>An instalment can take at most what is billed on it minus earlier scholarships and discounts, and never more
 *       than its net due. So a scholarship never pays a late fee; that has its own waiver.</li>
 *   <li>For a scheme with one fee item, only the part of the instalment that belongs to that item can be reduced.</li>
 *   <li>An instalment with an open online payment is left out. The parent may already have paid the old amount, and a
 *       different amount would stop that payment from being booked.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
class ScholarshipFees {
    static final Set<String> LEFT = Set.of("WITHDRAWN", "TRANSFERRED", "DROPPED");
    private final NamedParameterJdbcTemplate jdbc;

    record Instalment(UUID id, UUID accountId, String status, BigDecimal billed, BigDecimal netDue, boolean paymentOpen,
            Map<UUID, BigDecimal> billedByItem, Map<UUID, BigDecimal> reducedByItem) {
        BigDecimal reduced() {
            return reducedByItem.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal leftOfItem(UUID item) {
            return billedByItem.getOrDefault(item, BigDecimal.ZERO)
                    .subtract(reducedByItem.getOrDefault(item, BigDecimal.ZERO)).max(BigDecimal.ZERO);
        }

        /** The most a scholarship can take off this instalment; {@code item} null means all fee items. */
        BigDecimal limit(UUID item) {
            if (!"UNPAID".equals(status) || billedByItem.isEmpty()) return BigDecimal.ZERO;
            BigDecimal limit = netDue.min(billed.subtract(reduced()));
            return (item == null ? limit : limit.min(leftOfItem(item))).max(BigDecimal.ZERO);
        }
    }

    record StudentFees(boolean accountActive, List<Instalment> instalments) {
        static final StudentFees NONE = new StudentFees(true, List.of());

        BigDecimal billed(UUID item) {
            return instalments.stream().filter(i -> !"CANCELLED".equals(i.status()))
                    .map(i -> item == null ? i.billed() : i.billedByItem().getOrDefault(item, BigDecimal.ZERO))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    /** One student of a list. {@code left} is true when the student is no longer in the school in this session. */
    record Award(UUID id, UUID enrollmentId, UUID profileId, String studentName, BigDecimal computed, boolean left) {}

    /** One ledger entry: this much off this fee item of this instalment. */
    record Part(Instalment instalment, UUID feeHeadId, BigDecimal amount) {}

    /** {@code unusedReason} is null exactly when the whole amount is used. */
    record Plan(List<Part> parts, BigDecimal applied, BigDecimal unused, String unusedReason) {}

    /** The full scholarship of one student, before looking at what is still unpaid. */
    static BigDecimal amount(String benefitType, BigDecimal benefitValue, UUID item, StudentFees fees) {
        return "PERCENT".equals(benefitType)
                ? fees.billed(item).multiply(benefitValue).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                : benefitValue.setScale(2, RoundingMode.HALF_UP);
    }

    static Plan plan(BigDecimal amount, UUID item, StudentFees fees, boolean studentLeft) {
        if (studentLeft) return nothing(amount, "STUDENT_LEFT");
        if (fees.billed(item).signum() == 0) return nothing(amount, "NO_FEES");
        if (!fees.accountActive()) return nothing(amount, "ACCOUNT_CLOSED");
        List<Instalment> usable = fees.instalments().stream()
                .filter(i -> !i.paymentOpen() && i.limit(item).signum() > 0).toList();
        List<BigDecimal> shares = ScholarshipSplit.even(amount, usable.stream().map(i -> i.limit(item)).toList());
        List<Part> parts = new ArrayList<>();
        for (int i = 0; i < usable.size(); i++) {
            if (shares.get(i).signum() > 0) parts.addAll(byItem(usable.get(i), item, shares.get(i)));
        }
        BigDecimal applied = parts.stream().map(Part::amount).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        BigDecimal unused = amount.subtract(applied);
        if (unused.signum() == 0) return new Plan(parts, applied, unused, null);
        boolean paymentOpen = fees.instalments().stream().anyMatch(i -> i.paymentOpen() && i.limit(item).signum() > 0);
        boolean nothingUnpaid = fees.instalments().stream().noneMatch(i -> "UNPAID".equals(i.status()));
        return new Plan(parts, applied, unused,
                paymentOpen ? "ONLINE_PAYMENT_OPEN" : nothingUnpaid ? "ALL_PAID" : "DUES_TOO_SMALL");
    }

    private static Plan nothing(BigDecimal amount, String reason) {
        return new Plan(List.of(), BigDecimal.ZERO.setScale(2), amount, reason);
    }

    /** The ledger needs a fee item per entry. "All items" is shared in proportion to what is left of each item. */
    private static List<Part> byItem(Instalment instalment, UUID item, BigDecimal share) {
        if (item != null) return List.of(new Part(instalment, item, share));
        List<UUID> items = instalment.billedByItem().keySet().stream()
                .filter(id -> instalment.leftOfItem(id).signum() > 0).toList();
        List<BigDecimal> amounts = FeeHeadSplit.split(items.stream().map(instalment::leftOfItem).toList(), List.of(share)).get(0);
        List<Part> parts = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            if (amounts.get(i).signum() > 0) parts.add(new Part(instalment, items.get(i), amounts.get(i)));
        }
        return parts;
    }

    /** Looks at the student in the whole session, so a student who only moved to another class has not left. */
    List<Award> awards(UUID tenantId, UUID listId) {
        return jdbc.query("""
            SELECT a.scholarship_award_id, a.enrollment_id, e.student_profile_id, sp.full_name, a.computed_amount,
                   (sp.status IN (:left) OR NOT EXISTS (
                      SELECT 1 FROM app.student_enrollment now_in
                       WHERE now_in.tenant_id=e.tenant_id AND now_in.student_profile_id=e.student_profile_id
                         AND now_in.institution_id=e.institution_id AND now_in.academic_session_id=e.academic_session_id
                         AND now_in.outcome NOT IN (:left))) AS has_left
              FROM app.scholarship_award a
              JOIN app.student_enrollment e ON e.tenant_id=a.tenant_id AND e.enrollment_id=a.enrollment_id
              JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.student_profile_id=e.student_profile_id
             WHERE a.tenant_id=:tenantId AND a.list_id=:listId
             ORDER BY sp.full_name, a.scholarship_award_id
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("listId", listId).addValue("left", LEFT),
                (rs, n) -> new Award(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                        rs.getString(4), rs.getBigDecimal(5), rs.getBoolean(6)));
    }

    /**
     * The class fees of these students in one academic session, by student profile. With {@code lock} the instalments
     * stay locked until the end of the transaction; they are locked first and read after that.
     */
    Map<UUID, StudentFees> read(UUID tenantId, UUID institutionId, UUID sessionId, Collection<UUID> profileIds, boolean lock) {
        if (profileIds.isEmpty()) return Map.of();
        MapSqlParameterSource scope = new MapSqlParameterSource().addValue("tenantId", tenantId)
                .addValue("institutionId", institutionId).addValue("sessionId", sessionId).addValue("profileIds", profileIds);
        String from = """
              FROM app.student_fee_account sfa
              JOIN app.student_installment si
                ON si.tenant_id=sfa.tenant_id AND si.student_fee_account_id=sfa.student_fee_account_id
              JOIN app.fee_assignment fa ON fa.tenant_id=si.tenant_id AND fa.fee_assignment_id=si.fee_assignment_id
              JOIN app.fee_structure fs ON fs.tenant_id=fa.tenant_id AND fs.fee_structure_id=fa.fee_structure_id
              JOIN app.fee_structure_installment template
                ON template.tenant_id=fs.tenant_id AND template.fee_structure_id=fs.fee_structure_id
               AND template.installment_no=si.installment_no
             WHERE sfa.tenant_id=:tenantId AND sfa.student_profile_id IN (:profileIds)
               AND si.institution_id=:institutionId AND fs.academic_session_id=:sessionId
             ORDER BY si.student_fee_account_id, si.due_date, si.installment_no, si.student_installment_id
            """;
        if (lock) jdbc.queryForList("SELECT si.student_installment_id" + from + " FOR UPDATE OF si", scope);

        record Row(UUID profileId, boolean active, UUID accountId, UUID assignmentId, UUID structureId, UUID id, int no,
                BigDecimal billed, String status) {}
        List<Row> rows = jdbc.query("""
            SELECT sfa.student_profile_id, sfa.status AS account_status, si.student_fee_account_id, si.fee_assignment_id,
                   fs.fee_structure_id, si.student_installment_id, si.installment_no, si.billed_amount, si.status
            """ + from, scope, (rs, n) -> new Row(rs.getObject("student_profile_id", UUID.class),
                "ACTIVE".equals(rs.getString("account_status")), rs.getObject("student_fee_account_id", UUID.class),
                rs.getObject("fee_assignment_id", UUID.class), rs.getObject("fee_structure_id", UUID.class),
                rs.getObject("student_installment_id", UUID.class), rs.getInt("installment_no"),
                rs.getBigDecimal("billed_amount"), rs.getString("status")));
        if (rows.isEmpty()) return Map.of();

        MapSqlParameterSource ids = new MapSqlParameterSource().addValue("tenantId", tenantId)
                .addValue("ids", rows.stream().map(Row::id).toList())
                .addValue("structures", rows.stream().map(Row::structureId).distinct().toList());
        Map<UUID, BigDecimal> netDue = new HashMap<>();
        jdbc.query("""
            SELECT student_installment_id, net_due FROM app.v_installment_net_due
             WHERE tenant_id=:tenantId AND student_installment_id IN (:ids)
            """, ids, (RowCallbackHandler) rs -> netDue.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2)));
        Map<UUID, Map<UUID, BigDecimal>> reduced = new HashMap<>();
        jdbc.query("""
            SELECT student_installment_id, fee_head_id, sum(amount) FROM app.ledger_entry
             WHERE tenant_id=:tenantId AND student_installment_id IN (:ids) AND entry_type IN ('SCHOLARSHIP','CONCESSION')
             GROUP BY student_installment_id, fee_head_id
            """, ids, (RowCallbackHandler) rs -> reduced.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashMap<>())
                .put(rs.getObject(2, UUID.class), rs.getBigDecimal(3)));
        // Only the payment provider can close an open checkout, the same rule as OnlinePaymentCheckoutService.
        Set<UUID> paymentOpen = new HashSet<>(jdbc.queryForList("""
            SELECT DISTINCT pii.student_installment_id
              FROM app.payment_intent_item pii
              JOIN app.payment p ON p.tenant_id=pii.tenant_id AND p.payment_id=pii.payment_id
             WHERE pii.tenant_id=:tenantId AND pii.student_installment_id IN (:ids) AND p.status IN ('STARTED','PENDING')
            """, ids, UUID.class));
        // Same order as the charges of FeeAssignmentService, so the split per fee item is the same to the paisa.
        Map<UUID, Map<UUID, BigDecimal>> items = new HashMap<>();
        jdbc.query("""
            SELECT fee_structure_id, fee_head_id, amount FROM app.fee_structure_line
             WHERE tenant_id=:tenantId AND fee_structure_id IN (:structures) AND amount>0
             ORDER BY amount DESC, fee_head_id
            """, ids, (RowCallbackHandler) rs -> items.computeIfAbsent(rs.getObject(1, UUID.class), k -> new LinkedHashMap<>())
                .put(rs.getObject(2, UUID.class), rs.getBigDecimal(3)));

        Map<UUID, Map<UUID, BigDecimal>> billedByItem = new HashMap<>();
        Map<UUID, List<Row>> assignments = new LinkedHashMap<>();
        rows.forEach(row -> assignments.computeIfAbsent(row.assignmentId(), k -> new ArrayList<>()).add(row));
        for (List<Row> assignment : assignments.values()) {
            Map<UUID, BigDecimal> heads = items.get(assignment.get(0).structureId());
            if (heads == null) continue;
            List<Row> inOrder = assignment.stream().sorted(Comparator.comparingInt(Row::no)).toList();
            List<List<BigDecimal>> split = FeeHeadSplit.split(List.copyOf(heads.values()),
                    inOrder.stream().map(Row::billed).toList());
            for (int i = 0; i < inOrder.size(); i++) {
                Map<UUID, BigDecimal> part = new LinkedHashMap<>();
                int head = 0;
                for (UUID headId : heads.keySet()) part.put(headId, split.get(i).get(head++));
                billedByItem.put(inOrder.get(i).id(), part);
            }
        }

        Map<UUID, List<Instalment>> byProfile = new LinkedHashMap<>();
        Map<UUID, Boolean> active = new HashMap<>();
        for (Row row : rows) {
            active.put(row.profileId(), row.active());
            byProfile.computeIfAbsent(row.profileId(), k -> new ArrayList<>()).add(new Instalment(row.id(), row.accountId(),
                    row.status(), row.billed(), netDue.getOrDefault(row.id(), BigDecimal.ZERO), paymentOpen.contains(row.id()),
                    billedByItem.getOrDefault(row.id(), Map.of()), reduced.getOrDefault(row.id(), Map.of())));
        }
        Map<UUID, StudentFees> result = new HashMap<>();
        byProfile.forEach((profile, instalments) -> result.put(profile, new StudentFees(active.get(profile), instalments)));
        return result;
    }
}
