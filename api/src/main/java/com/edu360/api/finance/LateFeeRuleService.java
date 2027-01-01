package com.edu360.api.finance;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.time.TenantClock;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Late fee rules of one institution (LATE_FEE_RULES_SET, PO-T03, UD-63).
 * A rule is never edited: an instalment keeps the rule of its due date, so changing a rule would change old fines in
 * one night. To change the late fee, add a rule with a new start date; the earlier one keeps its own dues.
 */
@Service
@RequiredArgsConstructor
public class LateFeeRuleService {
    static final String ACTION = "LATE_FEE_RULES_SET";
    private static final BigDecimal MAX_MONEY = new BigDecimal("999999999999.99");

    private final NamedParameterJdbcTemplate jdbc;
    private final LateFeeAccess access;
    private final AuditLogService audit;
    private final TenantClock clock;

    public enum Mode { FLAT_DAILY, PERCENTAGE_MONTHLY, NONE }

    /**
     * CURRENT the newest started rule; PLANNED starts later; PAST replaced, still applies to dues in its period;
     * STOPPED no more fines for dues under it; CANCELLED stopped before it started, never counted.
     */
    public enum Phase { CURRENT, PLANNED, PAST, STOPPED, CANCELLED }

    public record RuleInput(UUID institutionId, Integer graceDays, Mode calculationMode, BigDecimal amountOrPercent,
            BigDecimal capAmount, LocalDate effectiveFrom) { }

    /** appliesUntil: the last due date under this rule, null while no later rule exists. */
    public record Rule(UUID id, UUID institutionId, int graceDays, Mode calculationMode, BigDecimal amountOrPercent,
            BigDecimal capAmount, LocalDate effectiveFrom, String status, LocalDate retiredOn, Phase phase,
            LocalDate appliesUntil) {
        /** A rule that was stopped before it started is not part of the timeline. */
        boolean counted() {
            return retiredOn == null || !retiredOn.isBefore(effectiveFrom);
        }

        Rule with(Phase newPhase, LocalDate until) {
            return new Rule(id, institutionId, graceDays, calculationMode, amountOrPercent, capAmount, effectiveFrom,
                    status, retiredOn, newPhase, until);
        }
    }

    @Transactional(readOnly = true)
    public Map<String, Object> list(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        access.requireRead(tenantId, actor, institutionId);
        LocalDate today = clock.today(tenantId);
        return Map.of("today", today, "items", rules(tenantId, institutionId, today));
    }

    @Transactional(readOnly = true)
    public Rule get(UUID tenantId, TenantPrincipal actor, UUID id) {
        UUID institutionId = institutionOf(tenantId, id);
        access.requireRead(tenantId, actor, institutionId);
        return find(tenantId, institutionId, id);
    }

    @Transactional
    public Rule create(UUID tenantId, TenantPrincipal actor, RuleInput input) {
        if (input == null || input.institutionId() == null) {
            throw new IllegalArgumentException("Choose an institution.");
        }
        access.require(tenantId, actor, ACTION, input.institutionId());
        access.requireInstitution(tenantId, input.institutionId());
        LocalDate today = clock.today(tenantId);
        RuleInput rule = validated(input, today);
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                INSERT INTO app.late_fee_rule (tenant_id, late_fee_rule_id, institution_id, grace_days, calculation_mode,
                       amount_or_percent, cap_amount, effective_from, status, created_by, updated_by)
                VALUES (:t, :id, :i, :grace, :mode, :amount, :cap, :start, 'ACTIVE', :actor, :actor)
                """, new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("i", rule.institutionId())
                    .addValue("grace", rule.graceDays()).addValue("mode", rule.calculationMode().name())
                    .addValue("amount", rule.amountOrPercent()).addValue("cap", rule.capAmount())
                    .addValue("start", rule.effectiveFrom()).addValue("actor", actor.userAccountId()));
        } catch (DuplicateKeyException sameStart) {
            throw new DuplicateResourceException(
                    "There is already a late fee rule that starts on this date. Stop that rule first, or choose another start date.");
        }
        audit.record(new AuditEntry(AuditEventType.CREATE, ACTION, "late_fee_rule", id, rule.institutionId(), null,
                values(rule), 1, "F", "SUCCESS"));
        return find(tenantId, rule.institutionId(), id);
    }

    /** Stops a rule from today. Fines already charged stay; new ones are not added. */
    @Transactional
    public Rule retire(UUID tenantId, TenantPrincipal actor, UUID id) {
        UUID institutionId = institutionOf(tenantId, id);
        access.require(tenantId, actor, ACTION, institutionId);
        LocalDate today = clock.today(tenantId);
        int changed = jdbc.update("""
            UPDATE app.late_fee_rule SET status='RETIRED', retired_on=:today, updated_by=:actor, updated_at=now()
             WHERE tenant_id=:t AND late_fee_rule_id=:id AND status='ACTIVE'
            """, new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("today", today)
                .addValue("actor", actor.userAccountId()));
        if (changed == 0) {
            throw new BusinessRuleViolationException("LATE_FEE_RULE_STOPPED", "This late fee rule is already stopped.");
        }
        audit.record(new AuditEntry(AuditEventType.EDIT, ACTION, "late_fee_rule", id, institutionId,
                Map.of("status", "ACTIVE"), Map.of("status", "RETIRED", "retired_on", today.toString()), 1, "F", "SUCCESS"));
        return find(tenantId, institutionId, id);
    }

    static RuleInput validated(RuleInput in, LocalDate today) {
        if (in.calculationMode() == null) throw invalid("calculationMode", "Choose how the late fee is charged.");
        if (in.effectiveFrom() == null) throw invalid("effectiveFrom", "Choose a start date.");
        if (in.effectiveFrom().isBefore(today)) {
            throw invalid("effectiveFrom", "The start date cannot be in the past. Fees that are already due are not fined.");
        }
        if (in.effectiveFrom().isAfter(today.plusYears(2))) {
            throw invalid("effectiveFrom", "The start date can be at most 2 years ahead.");
        }
        if (in.calculationMode() == Mode.NONE) {
            return new RuleInput(in.institutionId(), 0, Mode.NONE, BigDecimal.ZERO, null, in.effectiveFrom());
        }
        int grace = in.graceDays() == null ? 0 : in.graceDays();
        if (grace < 0 || grace > 365) throw invalid("graceDays", "Free days must be between 0 and 365.");
        BigDecimal amount = in.amountOrPercent();
        boolean percent = in.calculationMode() == Mode.PERCENTAGE_MONTHLY;
        if (amount == null || amount.signum() <= 0) {
            throw invalid("amountOrPercent", percent ? "Enter a percentage above 0." : "Enter an amount above 0.");
        }
        if (percent && amount.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw invalid("amountOrPercent", "The percentage cannot be more than 100.");
        }
        checkMoney("amountOrPercent", amount);
        if (in.capAmount() != null) {
            if (in.capAmount().signum() <= 0) throw invalid("capAmount", "The maximum must be above 0, or left empty.");
            checkMoney("capAmount", in.capAmount());
            if (!percent && in.capAmount().compareTo(amount) < 0) {
                throw invalid("capAmount", "The maximum cannot be less than the late fee of one day.");
            }
        }
        return new RuleInput(in.institutionId(), grace, in.calculationMode(), amount, in.capAmount(), in.effectiveFrom());
    }

    private static void checkMoney(String field, BigDecimal value) {
        if (value.stripTrailingZeros().scale() > 2) throw invalid(field, "Use at most 2 digits after the point.");
        if (value.compareTo(MAX_MONEY) > 0) throw invalid(field, "This number is too large.");
    }

    private static BusinessRuleViolationException invalid(String field, String message) {
        return new BusinessRuleViolationException("LATE_FEE_RULE_INVALID", message, field);
    }

    /** Newest start first. The same order decides the rule of an instalment in LateFeeCalculationService. */
    private List<Rule> rules(UUID tenantId, UUID institutionId, LocalDate today) {
        return withPhases(jdbc.query("""
            SELECT late_fee_rule_id, institution_id, grace_days, calculation_mode, amount_or_percent, cap_amount,
                   effective_from, status, retired_on
              FROM app.late_fee_rule
             WHERE tenant_id=:t AND institution_id=:i
             ORDER BY effective_from DESC, (status='ACTIVE') DESC, created_at DESC
            """, new MapSqlParameterSource("t", tenantId).addValue("i", institutionId), (rs, n) -> new Rule(
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3), Mode.valueOf(rs.getString(4)),
                rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getObject(7, LocalDate.class), rs.getString(8),
                rs.getObject(9, LocalDate.class), null, null)), today);
    }

    static List<Rule> withPhases(List<Rule> newestFirst, LocalDate today) {
        List<Rule> result = new ArrayList<>();
        LocalDate laterStart = null;
        boolean startedSeen = false;
        for (Rule rule : newestFirst) {
            if (!rule.counted()) {
                result.add(rule.with(Phase.CANCELLED, null));
                continue;
            }
            boolean started = !rule.effectiveFrom().isAfter(today);
            Phase phase = !"ACTIVE".equals(rule.status()) ? Phase.STOPPED
                    : !started ? Phase.PLANNED : startedSeen ? Phase.PAST : Phase.CURRENT;
            result.add(rule.with(phase, laterStart == null ? null : laterStart.minusDays(1)));
            startedSeen |= started;
            laterStart = rule.effectiveFrom();
        }
        return result;
    }

    private Rule find(UUID tenantId, UUID institutionId, UUID id) {
        return rules(tenantId, institutionId, clock.today(tenantId)).stream().filter(rule -> rule.id().equals(id))
                .findFirst().orElseThrow(() -> new ResourceNotFoundException("Late fee rule not found."));
    }

    private UUID institutionOf(UUID tenantId, UUID id) {
        return jdbc.queryForList("SELECT institution_id FROM app.late_fee_rule WHERE tenant_id=:t AND late_fee_rule_id=:id",
                new MapSqlParameterSource("t", tenantId).addValue("id", id), UUID.class).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Late fee rule not found."));
    }

    private static Map<String, Object> values(RuleInput rule) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("calculation_mode", rule.calculationMode().name());
        values.put("grace_days", rule.graceDays());
        values.put("amount_or_percent", rule.amountOrPercent());
        values.put("cap_amount", rule.capAmount());
        values.put("effective_from", rule.effectiveFrom().toString());
        return values;
    }
}
