package com.edu360.api.academic;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.learning.LearningAccess;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Exam patterns (EXAM_PATTERN_SET, D5 createExamPattern / listExamPatterns): the named parts of a paper, internal or
 * external, with their maximum and pass marks. A pattern is never edited, because papers and marks point at its parts.
 * A change makes a new version and retires the old one, which stays on the papers that already use it.
 */
@Service
public class ExamPatternService {
    private static final BigDecimal LARGEST = new BigDecimal("9999.99"), SMALLEST = new BigDecimal("0.01");
    private static final int MOST_PARTS = 20;
    private static final String SELECT = """
            SELECT p.exam_pattern_id AS "id", p.institution_id AS "institutionId", p.exam_rule_id AS "examRuleId",
                   p.pattern_name AS "patternName", p.version_no AS "versionNo", p.grading_scheme_version_id AS "gradingSchemeVersionId",
                   p.status AS "status", p.created_at AS "createdAt", p.created_by AS "createdBy", p.updated_at AS "updatedAt",
                   p.updated_by AS "updatedBy", p.row_version AS "version",
                   (SELECT count(*) FROM app.exam_schedule es WHERE es.tenant_id=p.tenant_id AND es.exam_pattern_id=p.exam_pattern_id) AS "paperCount"
              FROM app.exam_pattern p
            """;

    private final JdbcTemplate jdbc;
    private final ExamSetupAccess access;
    private final ExamRuleService rules;
    private final AuditLogService audit;

    public ExamPatternService(JdbcTemplate jdbc, ExamSetupAccess access, ExamRuleService rules, AuditLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.rules = rules;
        this.audit = audit;
    }

    public record ComponentRequest(String componentName, Boolean isInternal, BigDecimal maxMarks, BigDecimal passMarks) {}
    /** The rule and scheme may be left out: the active rule, and the scheme of that rule, are used. */
    public record CreateRequest(UUID institutionId, UUID examRuleId, String patternName, UUID gradingSchemeVersionId,
            List<ComponentRequest> components) {}
    public record VersionRequest(List<ComponentRequest> components) {}
    /** One part, in the shape the marks sheet sends to the browser. */
    public record Part(UUID componentId, String name, boolean isInternal, BigDecimal maxMarks, BigDecimal passMarks) {}
    /** What a paper takes from its pattern. */
    public record Totals(BigDecimal maxMarks, BigDecimal passMarks) {}

    @Transactional(readOnly = true)
    public Map<String, Object> list(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        UUID institution = access.authorizeRead(tenantId, actor, institutionId, "EXAM_PATTERN_SET", "EXAM_VIEW", "TENANT_OVERSIGHT_VIEW");
        if (institution == null) throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose a school or college.", "institutionId");
        List<Map<String, Object>> items = jdbc.queryForList(SELECT + """
                 WHERE p.tenant_id=? AND p.institution_id=? ORDER BY p.status, lower(p.pattern_name), p.version_no DESC
                """, tenantId, institution);
        Map<Object, List<Map<String, Object>>> parts = jdbc.queryForList("""
                SELECT exam_pattern_id, component_id, component_name, is_internal, max_marks, pass_marks FROM app.exam_pattern_component
                 WHERE tenant_id=? AND institution_id=? ORDER BY created_at, component_name
                """, tenantId, institution).stream().collect(Collectors.groupingBy(row -> row.get("exam_pattern_id")));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", items.stream().map(item -> withParts(item, parts.getOrDefault(item.get("id"), List.of()).stream().map(row -> new Part(
                (UUID) row.get("component_id"), (String) row.get("component_name"), Boolean.TRUE.equals(row.get("is_internal")),
                (BigDecimal) row.get("max_marks"), (BigDecimal) row.get("pass_marks"))).toList())).toList());
        body.put("canSet", access.can(tenantId, actor, "EXAM_PATTERN_SET", institution));
        body.put("activeRule", rules.active(tenantId, institution).orElse(null));
        return body;
    }

    @Transactional
    public Map<String, Object> create(UUID tenantId, TenantPrincipal actor, CreateRequest request) {
        if (request.institutionId() == null) throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose a school or college.", "institutionId");
        access.authorize(tenantId, actor, "EXAM_PATTERN_SET", request.institutionId());
        String name = ExamSetupAccess.name(request.patternName(), 2, 100, "Enter a name of 2 to 100 characters.", "patternName");
        ExamRuleService.ActiveRule rule = ruleFor(tenantId, request.institutionId(), request.components());
        if (request.examRuleId() != null && !request.examRuleId().equals(rule.id())) {
            throw new BusinessRuleViolationException("REFERENCE_NOT_FOUND", "This exam rule is no longer the active one. Reload the page and try again.", "examRuleId");
        }
        UUID scheme = request.gradingSchemeVersionId() == null ? rule.gradingSchemeVersionId() : request.gradingSchemeVersionId();
        if (!scheme.equals(rule.gradingSchemeVersionId())) {
            throw new BusinessRuleViolationException("REFERENCE_NOT_FOUND", "A pattern uses the grading scheme of the active exam rule.", "gradingSchemeVersionId");
        }
        access.lock(tenantId, "exam-pattern");
        Integer same = jdbc.queryForObject("SELECT count(*) FROM app.exam_pattern WHERE tenant_id=? AND institution_id=? AND lower(pattern_name)=lower(?)",
                Integer.class, tenantId, request.institutionId(), name);
        if (same != null && same > 0) {
            throw new BusinessRuleViolationException("EXAM_PATTERN_NAME_USED",
                    "A pattern with this name already exists. Make a new version of it, or use a different name.", "patternName");
        }
        return insert(tenantId, actor, request.institutionId(), rule, name, 1, request.components(), "added");
    }

    /** The parts changed: saves them as the next version and retires the one it replaces. */
    @Transactional
    public Map<String, Object> newVersion(UUID tenantId, TenantPrincipal actor, UUID id, VersionRequest request, String ifMatch) {
        access.lock(tenantId, "exam-pattern");
        Map<String, Object> old = one(tenantId, id);
        UUID institution = (UUID) old.get("institutionId");
        access.authorize(tenantId, actor, "EXAM_PATTERN_SET", institution);
        int version = LearningAccess.requireVersion(ifMatch);
        ExamRuleService.ActiveRule rule = ruleFor(tenantId, institution, request.components());
        close(tenantId, actor, id, version, old);
        // An older version cannot be the source: only one version is active, and close() refuses a retired one.
        return insert(tenantId, actor, institution, rule, (String) old.get("patternName"),
                ((Number) old.get("versionNo")).intValue() + 1, request.components(), "changed to a new version");
    }

    @Transactional
    public Map<String, Object> retire(UUID tenantId, TenantPrincipal actor, UUID id, String ifMatch) {
        access.lock(tenantId, "exam-pattern");
        Map<String, Object> old = one(tenantId, id);
        access.authorize(tenantId, actor, "EXAM_PATTERN_SET", (UUID) old.get("institutionId"));
        close(tenantId, actor, id, LearningAccess.requireVersion(ifMatch), old);
        return saved(tenantId, actor, id, AuditEventType.EDIT, "retired");
    }

    // ---------------------------------------------------------------- used by papers and marks

    /**
     * The totals for a paper that is given this pattern. A retired pattern can stay on a paper that already has it, but
     * cannot be newly chosen; a newly chosen one must still fit the active rule.
     */
    public Totals forPaper(UUID tenantId, UUID institutionId, UUID patternId, UUID currentPatternId) {
        String status = jdbc.query("SELECT status FROM app.exam_pattern WHERE tenant_id=? AND institution_id=? AND exam_pattern_id=?",
                rs -> rs.next() ? rs.getString(1) : null, tenantId, institutionId, patternId);
        if (status == null) throw new BusinessRuleViolationException("REFERENCE_NOT_FOUND", "Choose an exam pattern of this school or college.", "examPatternId");
        List<Part> parts = parts(tenantId, patternId);
        BigDecimal max = parts.stream().map(Part::maxMarks).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (!patternId.equals(currentPatternId)) {
            if (!"ACTIVE".equals(status)) throw new BusinessRuleViolationException("EXAM_PATTERN_RETIRED", "This exam pattern is retired. Choose an active one.", "examPatternId");
            rules.active(tenantId, institutionId).ifPresent(rule -> ExamRuleService.requireInside(rule, internal(parts), max, "examPatternId"));
        }
        return new Totals(max, parts.stream().map(Part::passMarks).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    /** The parts of a pattern in the order they were entered; empty when there is no pattern. */
    public List<Part> parts(UUID tenantId, UUID patternId) {
        if (patternId == null) return List.of();
        return jdbc.query("""
                SELECT component_id, component_name, is_internal, max_marks, pass_marks FROM app.exam_pattern_component
                 WHERE tenant_id=? AND exam_pattern_id=? ORDER BY created_at, component_name
                """, (rs, i) -> new Part(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3), rs.getBigDecimal(4), rs.getBigDecimal(5)),
                tenantId, patternId);
    }

    // ----------------------------------------------------------------

    private static BigDecimal internal(List<Part> parts) {
        return parts.stream().filter(Part::isInternal).map(Part::maxMarks).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Checks the parts, and that their internal share is inside the active rule, which is returned. */
    private ExamRuleService.ActiveRule ruleFor(UUID tenantId, UUID institution, List<ComponentRequest> components) {
        List<Part> parts = check(components);
        ExamRuleService.ActiveRule rule = rules.active(tenantId, institution).orElseThrow(() -> new BusinessRuleViolationException("EXAM_RULE_REQUIRED",
                "There is no active exam rule yet. The exam rule must be set and made active first."));
        ExamRuleService.requireInside(rule, internal(parts), parts.stream().map(Part::maxMarks).reduce(BigDecimal.ZERO, BigDecimal::add), "components");
        return rule;
    }

    static List<Part> check(List<ComponentRequest> components) {
        if (components == null || components.isEmpty() || components.size() > MOST_PARTS) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Add between 1 and " + MOST_PARTS + " parts.", "components");
        }
        Set<String> names = new HashSet<>();
        List<Part> parts = new ArrayList<>();
        for (ComponentRequest c : components) {
            if (c == null) throw new BusinessRuleViolationException("VALIDATION_FAILED", "Fill in every part.", "components");
            String name = ExamSetupAccess.name(c.componentName(), 1, 60, "Give every part a name of 1 to 60 characters, such as Theory.", "components");
            if (!names.add(name.toLowerCase(Locale.ROOT))) {
                throw new BusinessRuleViolationException("VALIDATION_FAILED", "The part \"" + name + "\" is listed twice.", "components");
            }
            if (c.isInternal() == null) throw new BusinessRuleViolationException("VALIDATION_FAILED", "Say whether \"" + name + "\" is internal or external.", "components");
            BigDecimal max = ExamSetupAccess.number(c.maxMarks(), SMALLEST, LARGEST, "The maximum marks of \"" + name + "\" must be more than 0, with at most two decimals.", "components");
            BigDecimal pass = ExamSetupAccess.number(c.passMarks(), BigDecimal.ZERO, max,
                    "The pass marks of \"" + name + "\" must be from 0 to its maximum. Enter 0 when the part has no pass marks.", "components");
            parts.add(new Part(null, name, c.isInternal(), max, pass));
        }
        return parts;
    }

    private Map<String, Object> insert(UUID tenantId, TenantPrincipal actor, UUID institution, ExamRuleService.ActiveRule rule, String name,
            int version, List<ComponentRequest> components, String what) {
        UUID id = UUID.randomUUID(), user = actor.userAccountId();
        jdbc.update("""
                INSERT INTO app.exam_pattern (tenant_id, exam_pattern_id, institution_id, exam_rule_id, pattern_name, version_no,
                    grading_scheme_version_id, created_by, updated_by) VALUES (?,?,?,?,?,?,?,?,?)
                """, tenantId, id, institution, rule.id(), name, version, rule.gradingSchemeVersionId(), user, user);
        // The table has no order column, so each part is stamped a millisecond after the one before it.
        OffsetDateTime at = com.edu360.api.time.SqlTime.nowUtc();
        for (Part part : check(components)) {
            jdbc.update("""
                    INSERT INTO app.exam_pattern_component (tenant_id, component_id, institution_id, exam_pattern_id, component_name,
                        is_internal, max_marks, pass_marks, created_at, created_by, updated_at, updated_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
                    """, tenantId, UUID.randomUUID(), institution, id, part.name(), part.isInternal(), part.maxMarks(), part.passMarks(), at, user, at, user);
            at = at.plusNanos(1_000_000);
        }
        return saved(tenantId, actor, id, AuditEventType.CREATE, what);
    }

    private void close(UUID tenantId, TenantPrincipal actor, UUID id, int version, Map<String, Object> old) {
        if (!"ACTIVE".equals(old.get("status"))) {
            throw new BusinessRuleViolationException("INVALID_STATUS_CHANGE", "This pattern is already retired. Open its active version.");
        }
        if (jdbc.update("UPDATE app.exam_pattern SET status='RETIRED', updated_by=? WHERE tenant_id=? AND exam_pattern_id=? AND row_version=? AND status='ACTIVE'",
                actor.userAccountId(), tenantId, id, version) == 0) throw LearningAccess.versionConflict();
    }

    private Map<String, Object> one(UUID tenantId, UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList(SELECT + " WHERE p.tenant_id=? AND p.exam_pattern_id=?", tenantId, id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Exam pattern not found.");
        return withParts(rows.get(0), parts(tenantId, id));
    }

    private static Map<String, Object> withParts(Map<String, Object> row, List<Part> parts) {
        Map<String, Object> item = new LinkedHashMap<>(row);
        item.put("components", parts);
        return item;
    }

    private Map<String, Object> saved(UUID tenantId, TenantPrincipal actor, UUID id, AuditEventType type, String what) {
        Map<String, Object> pattern = one(tenantId, id);
        UUID institution = (UUID) pattern.get("institutionId");
        audit.record(new AuditEntry(type, "EXAM_PATTERN_SET", "EXAM_PATTERN", id, institution, null, Map.of(
                "patternName", pattern.get("patternName"), "versionNo", pattern.get("versionNo"), "status", pattern.get("status"),
                "components", String.valueOf(pattern.get("components"))), 1, "N", "SUCCESS"));
        access.tellPrincipals(tenantId, institution, actor, "EXAM_PATTERN", id, ((Number) pattern.get("version")).intValue(),
                "Exam pattern " + what + ": " + pattern.get("patternName"),
                "The exam pattern \"" + pattern.get("patternName") + "\" (version " + pattern.get("versionNo") + ") was " + what + ".");
        return pattern;
    }
}
