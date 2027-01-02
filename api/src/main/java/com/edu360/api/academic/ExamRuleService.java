package com.edu360.api.academic;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.learning.LearningAccess;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Exam rules (EXAM_RULES_SET, D5 listExamRules / createExamRule / updateExamRule): how much of a paper may be internal
 * marks, and the grading scheme. In a university the Registrar sets one rule for all colleges. In a standalone school
 * or college the owner Admin sets it with no approval step, and the Principal is told [D1 C5].
 *
 * <p>A rule is a draft until it is made active; it then never changes. A change is a new version, and making that active
 * retires the one before it.
 */
@Service
public class ExamRuleService {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final String SELECT = """
            SELECT r.exam_rule_id AS "id", r.institution_id AS "institutionId", r.rule_name AS "ruleName",
                   r.internal_min_percent AS "internalMinPercent", r.internal_max_percent AS "internalMaxPercent",
                   r.grading_scheme_version_id AS "gradingSchemeVersionId",
                   g.scheme_name || ' v' || g.version_no AS "gradingSchemeName", r.version_no AS "versionNo",
                   r.effective_from AS "effectiveFrom", r.status AS "status", r.created_at AS "createdAt",
                   r.created_by AS "createdBy", r.updated_at AS "updatedAt", r.updated_by AS "updatedBy", r.row_version AS "version"
              FROM app.exam_rule r
              JOIN app.grading_scheme_version g ON g.tenant_id=r.tenant_id AND g.grading_scheme_version_id=r.grading_scheme_version_id
            """;

    private final JdbcTemplate jdbc;
    private final ExamSetupAccess access;
    private final AuditLogService audit;
    private com.edu360.api.time.TenantClock clock;

    public ExamRuleService(JdbcTemplate jdbc, ExamSetupAccess access, AuditLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.audit = audit;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTenantClock(com.edu360.api.time.TenantClock clock) { this.clock = clock; }

    /** The percentages are optional: a missing one means no limit on that side. */
    public record RuleRequest(UUID institutionId, String ruleName, BigDecimal internalMinPercent,
            BigDecimal internalMaxPercent, UUID gradingSchemeVersionId, LocalDate effectiveFrom) {}

    /** The rule in force for one institution. */
    public record ActiveRule(UUID id, String name, BigDecimal internalMinPercent, BigDecimal internalMaxPercent, UUID gradingSchemeVersionId) {}

    @Transactional(readOnly = true)
    public Map<String, Object> list(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        UUID institution = access.authorizeRead(tenantId, actor, institutionId, "EXAM_RULES_SET", "EXAM_PATTERN_SET", "EXAM_VIEW", "TENANT_OVERSIGHT_VIEW");
        boolean university = access.isUniversity(tenantId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", jdbc.queryForList(SELECT + """
                 WHERE r.tenant_id=? AND (?::uuid IS NULL OR r.institution_id IS NULL OR r.institution_id=?::uuid)
                 ORDER BY CASE r.status WHEN 'ACTIVE' THEN 0 WHEN 'DRAFT' THEN 1 ELSE 2 END, lower(r.rule_name), r.version_no DESC
                """, tenantId, institution, institution));
        boolean canSet = access.can(tenantId, actor, "EXAM_RULES_SET", university ? null : institution);
        body.put("canSet", canSet);
        // The choices of the form. Not everyone who sets rules may open the grading scheme list itself.
        body.put("gradingSchemes", !canSet ? List.of() : jdbc.queryForList("""
                SELECT grading_scheme_version_id AS "id", scheme_name || ' v' || version_no AS "name", status AS "status"
                  FROM app.grading_scheme_version WHERE tenant_id=? AND status<>'RETIRED' AND (?::boolean IS FALSE OR institution_id IS NULL)
                 ORDER BY status, lower(scheme_name), version_no DESC
                """, tenantId, university));
        body.put("wholeUniversity", university);
        return body;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> get(UUID tenantId, TenantPrincipal actor, UUID id) {
        Map<String, Object> rule = one(tenantId, id);
        access.authorizeRead(tenantId, actor, (UUID) rule.get("institutionId"), "EXAM_RULES_SET", "EXAM_PATTERN_SET", "EXAM_VIEW", "TENANT_OVERSIGHT_VIEW");
        return rule;
    }

    @Transactional
    public Map<String, Object> create(UUID tenantId, TenantPrincipal actor, RuleRequest request) {
        UUID institution = ruleInstitution(tenantId, request.institutionId());
        access.authorize(tenantId, actor, "EXAM_RULES_SET", institution);
        String name = check(tenantId, institution, request);
        access.lock(tenantId, "exam-rule");
        Map<String, Object> last = jdbc.query("""
                SELECT version_no, status, rule_name FROM app.exam_rule
                 WHERE tenant_id=? AND institution_id IS NOT DISTINCT FROM ?::uuid AND lower(rule_name)=lower(?)
                 ORDER BY version_no DESC LIMIT 1
                """, rs -> rs.next() ? Map.<String, Object>of("version", rs.getInt(1), "status", rs.getString(2), "name", rs.getString(3)) : null,
                tenantId, institution, name);
        if (last != null && "DRAFT".equals(last.get("status"))) {
            throw new BusinessRuleViolationException("EXAM_RULE_DRAFT_EXISTS",
                    "There is already a draft of this rule. Edit that draft, or make it active first.", "ruleName");
        }
        UUID id = UUID.randomUUID();
        int version = last == null ? 1 : (Integer) last.get("version") + 1;
        jdbc.update("""
                INSERT INTO app.exam_rule (tenant_id, exam_rule_id, institution_id, rule_name, internal_min_percent, internal_max_percent,
                    grading_scheme_version_id, version_no, effective_from, created_by, updated_by) VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """, tenantId, id, institution, last == null ? name : last.get("name"), request.internalMinPercent(), request.internalMaxPercent(),
                request.gradingSchemeVersionId(), version, request.effectiveFrom(), actor.userAccountId(), actor.userAccountId());
        return saved(tenantId, actor, id, AuditEventType.CREATE, null, "saved as a draft",
                "It is not used until it is made active.");
    }

    /** Only a draft can be edited. Name, scheme and start date are kept when left out; the percentages are taken as sent. */
    @Transactional
    public Map<String, Object> update(UUID tenantId, TenantPrincipal actor, UUID id, RuleRequest request, String ifMatch) {
        access.lock(tenantId, "exam-rule");
        Map<String, Object> before = one(tenantId, id);
        UUID institution = (UUID) before.get("institutionId");
        access.authorize(tenantId, actor, "EXAM_RULES_SET", institution);
        int version = LearningAccess.requireVersion(ifMatch);
        requireDraft(before);
        RuleRequest full = new RuleRequest(institution, request.ruleName() == null ? (String) before.get("ruleName") : request.ruleName(),
                request.internalMinPercent(), request.internalMaxPercent(),
                request.gradingSchemeVersionId() == null ? (UUID) before.get("gradingSchemeVersionId") : request.gradingSchemeVersionId(),
                request.effectiveFrom() == null ? ExaminationService.date(before.get("effectiveFrom")) : request.effectiveFrom());
        String name = check(tenantId, institution, full);
        if (!name.equalsIgnoreCase((String) before.get("ruleName"))) {
            if (((Number) before.get("versionNo")).intValue() > 1) {
                throw new BusinessRuleViolationException("EXAM_RULE_NAME_FIXED", "A new version keeps the name of the rule. Create a new rule to use another name.", "ruleName");
            }
            Integer taken = jdbc.queryForObject("""
                    SELECT count(*) FROM app.exam_rule WHERE tenant_id=? AND institution_id IS NOT DISTINCT FROM ?::uuid
                       AND lower(rule_name)=lower(?) AND exam_rule_id<>?
                    """, Integer.class, tenantId, institution, name, id);
            if (taken != null && taken > 0) {
                throw new BusinessRuleViolationException("EXAM_RULE_NAME_USED", "Another rule already has this name.", "ruleName");
            }
        }
        if (jdbc.update("""
                UPDATE app.exam_rule SET rule_name=?, internal_min_percent=?, internal_max_percent=?, grading_scheme_version_id=?,
                       effective_from=?, updated_by=? WHERE tenant_id=? AND exam_rule_id=? AND row_version=? AND status='DRAFT'
                """, name, full.internalMinPercent(), full.internalMaxPercent(), full.gradingSchemeVersionId(), full.effectiveFrom(),
                actor.userAccountId(), tenantId, id, version) == 0) throw LearningAccess.versionConflict();
        return saved(tenantId, actor, id, AuditEventType.EDIT, before, "changed (still a draft)", "It is not used until it is made active.");
    }

    @Transactional
    public Map<String, Object> activate(UUID tenantId, TenantPrincipal actor, UUID id, String ifMatch) {
        access.lock(tenantId, "exam-rule");
        Map<String, Object> before = one(tenantId, id);
        UUID institution = (UUID) before.get("institutionId");
        access.authorize(tenantId, actor, "EXAM_RULES_SET", institution);
        int version = LearningAccess.requireVersion(ifMatch);
        requireDraft(before);
        LocalDate from = ExaminationService.date(before.get("effectiveFrom"));
        if (from != null && from.isAfter(today(tenantId))) {
            throw new BusinessRuleViolationException("EXAM_RULE_NOT_STARTED",
                    "This rule starts on " + ExaminationService.words(from) + ". Make it active on that day, or change its start date.");
        }
        String scheme = jdbc.query("SELECT status FROM app.grading_scheme_version WHERE tenant_id=? AND grading_scheme_version_id=?",
                rs -> rs.next() ? rs.getString(1) : null, tenantId, before.get("gradingSchemeVersionId"));
        if (!"ACTIVE".equals(scheme)) {
            throw new BusinessRuleViolationException("GRADING_SCHEME_NOT_ACTIVE",
                    "The grading scheme of this rule is not active. Make that scheme active, or choose the active one in this rule.");
        }
        jdbc.update("""
                UPDATE app.exam_rule SET status='RETIRED', updated_by=?
                 WHERE tenant_id=? AND institution_id IS NOT DISTINCT FROM ?::uuid AND status='ACTIVE'
                """, actor.userAccountId(), tenantId, institution);
        if (jdbc.update("UPDATE app.exam_rule SET status='ACTIVE', updated_by=? WHERE tenant_id=? AND exam_rule_id=? AND row_version=? AND status='DRAFT'",
                actor.userAccountId(), tenantId, id, version) == 0) throw LearningAccess.versionConflict();
        return saved(tenantId, actor, id, AuditEventType.EDIT, before, "made active", "New exam patterns must follow it from now on.");
    }

    /** The institution's own active rule, else the university's. */
    public Optional<ActiveRule> active(UUID tenantId, UUID institutionId) {
        return jdbc.query("""
                SELECT exam_rule_id, rule_name, internal_min_percent, internal_max_percent, grading_scheme_version_id FROM app.exam_rule
                 WHERE tenant_id=? AND status='ACTIVE' AND (institution_id=? OR institution_id IS NULL) ORDER BY institution_id NULLS LAST LIMIT 1
                """, (rs, i) -> new ActiveRule(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4),
                        rs.getObject(5, UUID.class)), tenantId, institutionId).stream().findFirst();
    }

    /** Refuses when the internal part of the total is outside the rule. */
    static void requireInside(ActiveRule rule, BigDecimal internal, BigDecimal total, String field) {
        BigDecimal share = internal.multiply(HUNDRED);
        boolean low = rule.internalMinPercent() != null && share.compareTo(rule.internalMinPercent().multiply(total)) < 0;
        boolean high = rule.internalMaxPercent() != null && share.compareTo(rule.internalMaxPercent().multiply(total)) > 0;
        if (!low && !high) return;
        String allowed = rule.internalMinPercent() == null ? "at most " + plain(rule.internalMaxPercent()) + "%"
                : rule.internalMaxPercent() == null ? "at least " + plain(rule.internalMinPercent()) + "%"
                : "from " + plain(rule.internalMinPercent()) + "% to " + plain(rule.internalMaxPercent()) + "%";
        throw new BusinessRuleViolationException("EXAM_PATTERN_OUTSIDE_RULE", "Internal marks are "
                + plain(share.divide(total, 2, java.math.RoundingMode.HALF_UP)) + "% of the total. The exam rule \"" + rule.name()
                + "\" allows " + allowed + ".", field);
    }

    private static String plain(BigDecimal value) { return value.stripTrailingZeros().toPlainString(); }

    private LocalDate today(UUID tenantId) {
        return clock != null ? clock.today(tenantId) : LocalDate.now(com.edu360.api.time.TenantClock.DEFAULT_ZONE);
    }

    /** A university has one rule for all its colleges. A standalone rule belongs to its institution. */
    private UUID ruleInstitution(UUID tenantId, UUID requested) {
        if (access.isUniversity(tenantId)) {
            if (requested != null) {
                throw new BusinessRuleViolationException("VALIDATION_FAILED", "In a university the exam rule is for all colleges, so no institution can be chosen.", "institutionId");
            }
            return null;
        }
        List<UUID> known = jdbc.query("SELECT institution_id FROM app.institution WHERE tenant_id=? AND status<>'ARCHIVED' AND (?::uuid IS NULL OR institution_id=?::uuid)",
                (rs, i) -> rs.getObject(1, UUID.class), tenantId, requested, requested);
        if (known.isEmpty()) throw new ResourceNotFoundException("Institution not found.");
        if (known.size() > 1) throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose the institution.", "institutionId");
        return known.get(0);
    }

    private String check(UUID tenantId, UUID institution, RuleRequest request) {
        String name = ExamSetupAccess.name(request.ruleName(), 2, 150, "Enter a name of 2 to 150 characters.", "ruleName");
        BigDecimal min = request.internalMinPercent(), max = request.internalMaxPercent();
        if (min != null) ExamSetupAccess.number(min, BigDecimal.ZERO, HUNDRED, "Enter a percentage from 0 to 100, with at most two decimals.", "internalMinPercent");
        if (max != null) ExamSetupAccess.number(max, BigDecimal.ZERO, HUNDRED, "Enter a percentage from 0 to 100, with at most two decimals.", "internalMaxPercent");
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "The highest percentage cannot be below the lowest.", "internalMaxPercent");
        }
        if (request.effectiveFrom() == null) throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose the start date.", "effectiveFrom");
        if (request.gradingSchemeVersionId() == null) throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose a grading scheme.", "gradingSchemeVersionId");
        Integer schemes = jdbc.queryForObject("""
                SELECT count(*) FROM app.grading_scheme_version WHERE tenant_id=? AND grading_scheme_version_id=? AND status<>'RETIRED'
                   AND (institution_id IS NULL OR institution_id=?::uuid)
                """, Integer.class, tenantId, request.gradingSchemeVersionId(), institution);
        if (schemes == null || schemes == 0) {
            throw new BusinessRuleViolationException("REFERENCE_NOT_FOUND", "Choose a grading scheme that is still in use here.", "gradingSchemeVersionId");
        }
        return name;
    }

    private static void requireDraft(Map<String, Object> rule) {
        if (!"DRAFT".equals(rule.get("status"))) {
            throw new BusinessRuleViolationException("INVALID_STATUS_CHANGE", "Only a draft rule can be changed or made active. Create a new version instead.");
        }
    }

    private Map<String, Object> one(UUID tenantId, UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList(SELECT + " WHERE r.tenant_id=? AND r.exam_rule_id=?", tenantId, id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Exam rule not found.");
        return rows.get(0);
    }

    private Map<String, Object> saved(UUID tenantId, TenantPrincipal actor, UUID id, AuditEventType type, Map<String, Object> before,
            String what, String then) {
        Map<String, Object> rule = one(tenantId, id);
        UUID institution = (UUID) rule.get("institutionId");
        audit.record(new AuditEntry(type, "EXAM_RULES_SET", "EXAM_RULE", id, institution, facts(before), facts(rule), 1, "N", "SUCCESS"));
        access.tellPrincipals(tenantId, institution, actor, "EXAM_RULE", id, ((Number) rule.get("version")).intValue(),
                "Exam rule " + what + ": " + rule.get("ruleName"),
                "The exam rule \"" + rule.get("ruleName") + "\" (version " + rule.get("versionNo") + ") was " + what + ". " + then);
        return rule;
    }

    private static Map<String, Object> facts(Map<String, Object> rule) {
        if (rule == null) return null;
        Map<String, Object> facts = new LinkedHashMap<>();
        for (String key : List.of("ruleName", "versionNo", "status", "internalMinPercent", "internalMaxPercent", "gradingSchemeVersionId", "effectiveFrom")) {
            facts.put(key, rule.get(key) == null ? null : String.valueOf(rule.get(key)));
        }
        return facts;
    }
}
