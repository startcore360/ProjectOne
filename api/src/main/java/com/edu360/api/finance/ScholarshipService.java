package com.edu360.api.finance;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.idempotency.IdempotencyService;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Scholarship schemes and the lists of students who get them (WF-31, UD-60 to UD-62).
 *
 * WHAT: the Accountant (SCHOLARSHIP_MANAGE) creates a scheme, picks students by hand with a reason, and sends the list
 * for approval. {@link ScholarshipListApprovalOutcomeHandler} takes the money off the fees at the final approval.
 * HOW: the specification has an "eligibility run" that finds students by a rule. UD-62 decided there are no rules, so
 * that operation takes the picked students instead and the scheme stores {@link #MANUAL_RULE}.
 * WHY locks: sending a list and retiring a scheme both lock the scheme row first. So a scheme cannot be retired while a
 * list waits, and one student cannot be on two waiting lists of the same scheme.
 */
@Service
@RequiredArgsConstructor
public class ScholarshipService {
    static final String MANUAL_RULE = "{\"method\":\"MANUAL\"}";
    static final int MAX_STUDENTS = 500;
    private static final int MAX_CANDIDATES = 200;
    private static final BigDecimal MAX_AMOUNT = BigDecimal.valueOf(10_000_000);
    private static final String MANAGE = "SCHOLARSHIP_MANAGE";
    private static final String CLASS_NAME = """
        COALESCE(sc.class_name || '-' || sec.section_name, concat_ws(' ', pr.program_name, sem.label, sec.section_name))""";
    private static final String CLASS_JOINS = """
              JOIN app.section sec ON sec.tenant_id=e.tenant_id AND sec.section_id=e.section_id
              LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.class_id=sec.class_id
              LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.semester_id=sec.semester_id
              LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
              LEFT JOIN app.program pr ON pr.tenant_id=py.tenant_id AND pr.program_id=py.program_id
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final ScholarshipFees fees;
    private final ScholarshipApprovalRequests approvals;
    private final IdempotencyService idempotency;
    private final AuditLogService audit;

    public record SchemeRequest(UUID institutionId, UUID academicSessionId, UUID feePolicyId, String schemeName,
            String benefitType, BigDecimal benefitValue, UUID feeHeadId, String status) {}

    public record Pick(UUID enrollmentId, String reason) {}

    public record PickRequest(List<Pick> students) {}

    private record Scheme(UUID id, UUID institutionId, UUID sessionId, String name, String benefitType,
            BigDecimal benefitValue, UUID feeHeadId, String status, int version) {}

    private record AwardList(UUID id, UUID schemeId, String status) {}


    // ------------------------------------------------------------------------------------------------ schemes

    /** The choices of the scheme form. */
    @Transactional(readOnly = true)
    public Map<String, Object> options(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        authorizeManage(tenantId, actor, institutionId);
        MapSqlParameterSource scope = new MapSqlParameterSource().addValue("tenantId", tenantId)
                .addValue("institutionId", institutionId);
        return Map.of(
                "academicYears", jdbc.queryForList("""
                    SELECT academic_session_id AS id, session_label AS name, status FROM app.academic_session
                     WHERE tenant_id=:tenantId AND (institution_id IS NULL OR institution_id=:institutionId)
                       AND status IN ('ACTIVE','PLANNED')
                     ORDER BY status, start_date DESC
                    """, scope),
                "feePolicies", jdbc.queryForList("""
                    SELECT fee_policy_id AS id, policy_name AS name FROM app.fee_policy
                     WHERE tenant_id=:tenantId AND (institution_id IS NULL OR institution_id=:institutionId)
                       AND status='PUBLISHED'
                     ORDER BY institution_id NULLS LAST, version_no DESC
                    """, scope),
                "feeHeads", jdbc.queryForList("""
                    SELECT fee_head_id AS id, fee_head_name AS name FROM app.fee_head
                     WHERE tenant_id=:tenantId AND status='ACTIVE' ORDER BY fee_head_name
                    """, scope));
    }

    private static final String SCHEME_ROWS = """
        SELECT s.scholarship_scheme_id AS "scholarshipSchemeId", s.institution_id AS "institutionId",
               s.scheme_name AS "schemeName", s.academic_session_id AS "academicSessionId",
               ac.session_label AS "academicYearName", s.fee_policy_id AS "feePolicyId",
               fp.policy_name AS "feePolicyName", s.benefit_type AS "benefitType", s.benefit_value AS "benefitValue",
               s.fee_head_id AS "feeHeadId", fh.fee_head_name AS "feeHeadName", s.status, s.row_version AS version
          FROM app.scholarship_scheme s
          LEFT JOIN app.academic_session ac ON ac.tenant_id=s.tenant_id AND ac.academic_session_id=s.academic_session_id
          LEFT JOIN app.fee_policy fp ON fp.tenant_id=s.tenant_id AND fp.fee_policy_id=s.fee_policy_id
          LEFT JOIN app.fee_head fh ON fh.tenant_id=s.tenant_id AND fh.fee_head_id=s.fee_head_id
         WHERE s.tenant_id=:tenantId
        """;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listSchemes(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        authorizeRead(tenantId, actor, institutionId);
        return jdbc.queryForList(SCHEME_ROWS + """
               AND s.institution_id=:institutionId
             ORDER BY CASE s.status WHEN 'ACTIVE' THEN 1 WHEN 'DRAFT' THEN 2 ELSE 3 END, s.created_at DESC
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getScheme(UUID tenantId, TenantPrincipal actor, UUID schemeId) {
        Scheme scheme = scheme(tenantId, schemeId, false);
        authorizeRead(tenantId, actor, scheme.institutionId());
        return jdbc.queryForMap(SCHEME_ROWS + " AND s.scholarship_scheme_id=:schemeId",
                new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("schemeId", schemeId));
    }

    /** {@code claimId} is the idempotency claim of this request, or null; it is completed in this transaction. */
    @Transactional
    public Map<String, Object> createScheme(UUID tenantId, TenantPrincipal actor, SchemeRequest request, UUID claimId) {
        if (request.institutionId() == null) throw invalid("institutionId", "Choose a school or college.");
        authorizeManage(tenantId, actor, request.institutionId());
        String status = request.status() == null ? "DRAFT" : request.status();
        if (!List.of("DRAFT", "ACTIVE").contains(status)) throw invalid("status", "A new scheme is a draft or in use.");
        String name = validate(tenantId, request.institutionId(), request);
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                INSERT INTO app.scholarship_scheme
                  (tenant_id, scholarship_scheme_id, institution_id, fee_policy_id, academic_session_id, scheme_name,
                   eligibility_rule, benefit_type, benefit_value, fee_head_id, status, created_by, updated_by)
                VALUES (:tenantId, :id, :institutionId, :policyId, :sessionId, :name, CAST(:rule AS jsonb),
                        :benefitType, :benefitValue, :feeHeadId, :status, :actorId, :actorId)
                """, schemeValues(tenantId, actor, request, name, status).addValue("id", id)
                    .addValue("institutionId", request.institutionId()).addValue("rule", MANUAL_RULE));
        } catch (DuplicateKeyException ex) {
            throw nameTaken();
        }
        record(AuditEventType.CREATE, MANAGE, "SCHOLARSHIP_SCHEME", id, request.institutionId(), null,
                schemeFacts(request.benefitType(), request.benefitValue(), status), 1);
        return completed(tenantId, actor, claimId, Map.of("scholarshipSchemeId", id, "status", status, "version", 1));
    }

    /**
     * With a name in the request the whole draft is replaced (an empty fee item means all items). Without a name only
     * the status changes. A scheme only moves forward: draft, in use, closed.
     */
    @Transactional
    public Map<String, Object> updateScheme(UUID tenantId, TenantPrincipal actor, UUID schemeId, String ifMatch,
            SchemeRequest request) {
        Scheme before = scheme(tenantId, schemeId, true);
        authorizeManage(tenantId, actor, before.institutionId());
        if (ifMatch == null || ifMatch.isBlank()) {
            throw new BusinessRuleViolationException("IF_MATCH_REQUIRED", "Refresh the page and try again.");
        }
        if (!String.valueOf(before.version()).equals(ifMatch.replace("W/", "").replace("\"", "").trim())) {
            throw new BusinessRuleViolationException("VERSION_CONFLICT",
                    "Someone else changed this scheme. Refresh the page and try again.");
        }
        String status = request.status() == null ? before.status() : request.status();
        boolean edit = request.schemeName() != null;
        if (edit && !"DRAFT".equals(before.status())) {
            throw new BusinessRuleViolationException("INVALID_STATUS_CHANGE",
                    "Only a draft scheme can be changed. Close this one and create a new scheme.");
        }
        boolean moves = switch (before.status()) {
            case "DRAFT" -> List.of("DRAFT", "ACTIVE", "RETIRED").contains(status);
            case "ACTIVE" -> List.of("ACTIVE", "RETIRED").contains(status);
            default -> status.equals(before.status());
        };
        if (!moves) {
            throw new BusinessRuleViolationException("INVALID_STATUS_CHANGE", "This scheme cannot go to that status.");
        }
        if ("RETIRED".equals(status) && !"RETIRED".equals(before.status()) && Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app.scholarship_award_list
                                WHERE tenant_id=:tenantId AND scholarship_scheme_id=:schemeId AND status='PENDING_APPROVAL')
                """, Map.of("tenantId", tenantId, "schemeId", schemeId), Boolean.class))) {
            throw new BusinessRuleViolationException("SCHOLARSHIP_LIST_WAITING",
                    "A list of this scheme is waiting for approval. Close the scheme after it is decided.");
        }
        if (edit) {
            String name = validate(tenantId, before.institutionId(), request);
            try {
                jdbc.update("""
                    UPDATE app.scholarship_scheme
                       SET fee_policy_id=:policyId, academic_session_id=:sessionId, scheme_name=:name,
                           benefit_type=:benefitType, benefit_value=:benefitValue, fee_head_id=:feeHeadId,
                           status=:status, updated_at=now(), updated_by=:actorId
                     WHERE tenant_id=:tenantId AND scholarship_scheme_id=:id
                    """, schemeValues(tenantId, actor, request, name, status).addValue("id", schemeId));
            } catch (DuplicateKeyException ex) {
                throw nameTaken();
            }
            // A list keeps the year it was picked for. If the draft moved to another year, its lists would not match.
            if (!before.sessionId().equals(request.academicSessionId()) && Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM app.scholarship_award_list
                                    WHERE tenant_id=:tenantId AND scholarship_scheme_id=:schemeId)
                    """, Map.of("tenantId", tenantId, "schemeId", schemeId), Boolean.class))) {
                throw invalid("academicSessionId", "Students are already picked for this scheme, so the year cannot change.");
            }
        } else {
            jdbc.update("""
                UPDATE app.scholarship_scheme SET status=:status, updated_at=now(), updated_by=:actorId
                 WHERE tenant_id=:tenantId AND scholarship_scheme_id=:id
                """, new MapSqlParameterSource().addValue("status", status).addValue("actorId", actor.userAccountId())
                    .addValue("tenantId", tenantId).addValue("id", schemeId));
        }
        record(AuditEventType.EDIT, MANAGE, "SCHOLARSHIP_SCHEME", schemeId, before.institutionId(),
                schemeFacts(before.benefitType(), before.benefitValue(), before.status()),
                edit ? schemeFacts(request.benefitType(), request.benefitValue(), status)
                        : schemeFacts(before.benefitType(), before.benefitValue(), status), 1);
        Scheme after = scheme(tenantId, schemeId, false);
        return Map.of("scholarshipSchemeId", schemeId, "status", after.status(), "version", after.version());
    }

    // ------------------------------------------------------------------------------------------------ picking students

    /** Students of the school in the year of the scheme, to pick from. */
    @Transactional(readOnly = true)
    public Map<String, Object> candidates(UUID tenantId, TenantPrincipal actor, UUID schemeId, String query, UUID sectionId) {
        Scheme scheme = scheme(tenantId, schemeId, false);
        authorizeManage(tenantId, actor, scheme.institutionId());
        MapSqlParameterSource scope = new MapSqlParameterSource().addValue("tenantId", tenantId)
                .addValue("institutionId", scheme.institutionId()).addValue("sessionId", scheme.sessionId())
                .addValue("schemeId", schemeId).addValue("sectionId", sectionId)
                .addValue("limit", MAX_CANDIDATES + 1)
                .addValue("search", query == null || query.isBlank() ? null
                        : "%" + query.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        List<Map<String, Object>> students = jdbc.queryForList("SELECT e.enrollment_id AS \"enrollmentId\", sp.full_name AS \"studentName\", "
                + "sp.student_code AS \"studentCode\", " + CLASS_NAME + " AS \"className\", " + """
                   EXISTS (SELECT 1 FROM app.scholarship_award a
                             JOIN app.scholarship_award_list l ON l.tenant_id=a.tenant_id AND l.list_id=a.list_id
                             JOIN app.student_enrollment other
                               ON other.tenant_id=a.tenant_id AND other.enrollment_id=a.enrollment_id
                            WHERE a.tenant_id=e.tenant_id AND l.scholarship_scheme_id=:schemeId
                              AND other.student_profile_id=e.student_profile_id
                              AND (l.status='PENDING_APPROVAL' OR (l.status='APPROVED' AND a.applied_amount>0))) AS "hasThisScheme"
              FROM app.student_enrollment e
              JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.student_profile_id=e.student_profile_id
            """ + CLASS_JOINS + """
             WHERE e.tenant_id=:tenantId AND e.institution_id=:institutionId AND e.academic_session_id=:sessionId
               AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL AND sp.status='ACTIVE'
               AND (CAST(:sectionId AS uuid) IS NULL OR e.section_id=CAST(:sectionId AS uuid))
               AND (CAST(:search AS text) IS NULL OR sp.full_name ILIKE :search OR sp.student_code ILIKE :search)
             ORDER BY sp.full_name, sp.student_code LIMIT :limit
            """, scope);
        List<Map<String, Object>> sections = jdbc.queryForList("SELECT DISTINCT sec.section_id AS id, " + CLASS_NAME + " AS name "
                + "FROM app.student_enrollment e " + CLASS_JOINS + """
             WHERE e.tenant_id=:tenantId AND e.institution_id=:institutionId AND e.academic_session_id=:sessionId
               AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL
             ORDER BY name
            """, scope);
        boolean more = students.size() > MAX_CANDIDATES;
        return Map.of("students", more ? students.subList(0, MAX_CANDIDATES) : students, "sections", sections, "more", more);
    }

    /** Makes a draft list from the picked students. This is the "eligibility run" of the API specification (UD-62). */
    @Transactional
    public Map<String, Object> pickStudents(UUID tenantId, TenantPrincipal actor, UUID schemeId, PickRequest request, UUID claimId) {
        Scheme scheme = scheme(tenantId, schemeId, true);
        authorizeManage(tenantId, actor, scheme.institutionId());
        requireActive(scheme);
        Map<UUID, String> picks = picks(request);
        if (picks.isEmpty()) throw empty();
        UUID listId = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO app.scholarship_award_list
              (tenant_id, list_id, institution_id, scholarship_scheme_id, status, created_by, updated_by)
            VALUES (:tenantId, :listId, :institutionId, :schemeId, 'DRAFT', :actorId, :actorId)
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("listId", listId)
                .addValue("institutionId", scheme.institutionId()).addValue("schemeId", schemeId)
                .addValue("actorId", actor.userAccountId()));
        savePicks(tenantId, actor, scheme, listId, picks);
        record(AuditEventType.CREATE, MANAGE, ScholarshipApprovalRequests.SUBJECT, listId, scheme.institutionId(), null,
                Map.of("status", "DRAFT", "students", picks.size()), picks.size());
        return completed(tenantId, actor, claimId, Map.of("listId", listId, "status", "DRAFT", "students", picks.size()));
    }

    /** Replaces the students of a draft or rejected list. */
    @Transactional
    public Map<String, Object> replaceStudents(UUID tenantId, TenantPrincipal actor, UUID listId, PickRequest request) {
        Scheme scheme = scheme(tenantId, list(tenantId, listId, false).schemeId(), false);
        authorizeManage(tenantId, actor, scheme.institutionId());
        AwardList list = list(tenantId, listId, true);
        requireOpen(list);
        Map<UUID, String> picks = picks(request);
        MapSqlParameterSource scope = new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("listId", listId);
        int before = jdbc.update("DELETE FROM app.scholarship_award WHERE tenant_id=:tenantId AND list_id=:listId", scope);
        savePicks(tenantId, actor, scheme, listId, picks);
        jdbc.update("""
            UPDATE app.scholarship_award_list SET updated_at=now(), updated_by=:actorId
             WHERE tenant_id=:tenantId AND list_id=:listId
            """, scope.addValue("actorId", actor.userAccountId()));
        record(AuditEventType.EDIT, MANAGE, ScholarshipApprovalRequests.SUBJECT, listId, scheme.institutionId(),
                Map.of("students", before), Map.of("students", picks.size()), picks.size());
        return Map.of("listId", listId, "status", list.status(), "students", picks.size());
    }

    private void savePicks(UUID tenantId, TenantPrincipal actor, Scheme scheme, UUID listId, Map<UUID, String> picks) {
        if (picks.isEmpty()) return;
        Map<UUID, UUID> profiles = new LinkedHashMap<>();
        jdbc.query("""
            SELECT e.enrollment_id, e.student_profile_id
              FROM app.student_enrollment e
              JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.student_profile_id=e.student_profile_id
             WHERE e.tenant_id=:tenantId AND e.enrollment_id IN (:ids) AND e.institution_id=:institutionId
               AND e.academic_session_id=:sessionId AND e.outcome='IN_PROGRESS' AND e.ended_on IS NULL AND sp.status='ACTIVE'
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("ids", picks.keySet())
                .addValue("institutionId", scheme.institutionId()).addValue("sessionId", scheme.sessionId()),
                (RowCallbackHandler) rs -> profiles.put(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)));
        if (profiles.size() != picks.size()) {
            throw new BusinessRuleViolationException("SCHOLARSHIP_STUDENT_NOT_IN_SCHOOL",
                    (picks.size() - profiles.size()) + " of the picked students are not in this school in the year of the scheme. "
                            + "Remove them and try again.", "students");
        }
        if (new HashSet<>(profiles.values()).size() != profiles.size()) throw twice();
        refuseSecondAward(tenantId, scheme, listId, profiles.values());
        Map<UUID, ScholarshipFees.StudentFees> dues = fees.read(tenantId, scheme.institutionId(), scheme.sessionId(),
                profiles.values(), false);
        jdbc.batchUpdate("""
            INSERT INTO app.scholarship_award
              (tenant_id, scholarship_award_id, institution_id, list_id, enrollment_id, computed_amount, pick_reason,
               created_by, updated_by)
            VALUES (:tenantId, :awardId, :institutionId, :listId, :enrollmentId, :amount, :reason, :actorId, :actorId)
            """, picks.entrySet().stream().map(pick -> new MapSqlParameterSource().addValue("tenantId", tenantId)
                .addValue("awardId", UUID.randomUUID()).addValue("institutionId", scheme.institutionId())
                .addValue("listId", listId).addValue("enrollmentId", pick.getKey())
                .addValue("amount", amount(scheme, dues.get(profiles.get(pick.getKey()))))
                .addValue("reason", pick.getValue()).addValue("actorId", actor.userAccountId()))
                .toArray(MapSqlParameterSource[]::new));
    }

    /** One student gets one scheme once. A list that was approved but took nothing off does not count. */
    private void refuseSecondAward(UUID tenantId, Scheme scheme, UUID listId, Collection<UUID> profileIds) {
        List<String> names = jdbc.queryForList("""
            SELECT DISTINCT sp.full_name
              FROM app.scholarship_award a
              JOIN app.scholarship_award_list l ON l.tenant_id=a.tenant_id AND l.list_id=a.list_id
              JOIN app.student_enrollment e ON e.tenant_id=a.tenant_id AND e.enrollment_id=a.enrollment_id
              JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.student_profile_id=e.student_profile_id
             WHERE a.tenant_id=:tenantId AND l.scholarship_scheme_id=:schemeId AND l.list_id<>:listId
               AND e.student_profile_id IN (:profileIds)
               AND (l.status='PENDING_APPROVAL' OR (l.status='APPROVED' AND a.applied_amount>0))
             ORDER BY sp.full_name
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("schemeId", scheme.id())
                .addValue("listId", listId).addValue("profileIds", profileIds), String.class);
        if (!names.isEmpty()) {
            throw new BusinessRuleViolationException("SCHOLARSHIP_ALREADY_GIVEN",
                    "Already in another list of this scheme: " + some(names) + ". Remove them and try again.", "students");
        }
    }

    // ------------------------------------------------------------------------------------------------ lists

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listAwardLists(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        authorizeRead(tenantId, actor, institutionId);
        return jdbc.queryForList(LIST_ROWS + " AND l.institution_id=:institutionId ORDER BY l.run_at DESC, l.list_id",
                new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId));
    }

    private static final String LIST_ROWS = """
        SELECT l.list_id AS "listId", l.scholarship_scheme_id AS "scholarshipSchemeId", s.scheme_name AS "schemeName",
               s.status AS "schemeStatus", s.institution_id AS "institutionId", ac.session_label AS "academicYearName",
               l.status, l.run_at AS "createdAt", ar.status AS "requestStatus", totals.students,
               totals.amount AS "totalAmount", totals.applied AS "appliedAmount",
               (SELECT st.remark FROM app.approval_step st
                 WHERE st.tenant_id=l.tenant_id AND st.approval_request_id=l.approval_request_id AND st.decision='REJECTED'
                 ORDER BY st.step_no DESC LIMIT 1) AS "decisionNote"
          FROM app.scholarship_award_list l
          JOIN app.scholarship_scheme s ON s.tenant_id=l.tenant_id AND s.scholarship_scheme_id=l.scholarship_scheme_id
          LEFT JOIN app.academic_session ac ON ac.tenant_id=s.tenant_id AND ac.academic_session_id=s.academic_session_id
          LEFT JOIN app.approval_request ar ON ar.tenant_id=l.tenant_id AND ar.approval_request_id=l.approval_request_id
          CROSS JOIN LATERAL (
                SELECT count(*) AS students, COALESCE(sum(a.computed_amount),0) AS amount, sum(a.applied_amount) AS applied
                  FROM app.scholarship_award a WHERE a.tenant_id=l.tenant_id AND a.list_id=l.list_id) totals
         WHERE l.tenant_id=:tenantId
        """;

    /**
     * The list with its students. Until the approval, {@code usable} is what could be taken off today; it can still
     * change when a parent pays. After the approval it is what was really taken off.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> getAwardList(UUID tenantId, TenantPrincipal actor, UUID listId) {
        Scheme scheme = scheme(tenantId, list(tenantId, listId, false).schemeId(), false);
        authorizeRead(tenantId, actor, scheme.institutionId());
        Map<String, Object> result = new LinkedHashMap<>(jdbc.queryForMap(LIST_ROWS + " AND l.list_id=:listId",
                new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("listId", listId)));
        boolean approved = "APPROVED".equals(result.get("status"));
        boolean open = List.of("DRAFT", "REJECTED").contains(String.valueOf(result.get("status")));
        Map<UUID, Map<String, Object>> saved = new HashMap<>();
        jdbc.query("SELECT a.scholarship_award_id, a.pick_reason, a.applied_amount, a.unused_reason, sp.student_code, "
                + CLASS_NAME + " AS class_name " + """
              FROM app.scholarship_award a
              JOIN app.student_enrollment e ON e.tenant_id=a.tenant_id AND e.enrollment_id=a.enrollment_id
              JOIN app.student_profile sp ON sp.tenant_id=e.tenant_id AND sp.student_profile_id=e.student_profile_id
            """ + CLASS_JOINS + " WHERE a.tenant_id=:tenantId AND a.list_id=:listId",
                new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("listId", listId),
                (RowCallbackHandler) rs -> {
                    Map<String, Object> row = new HashMap<>();
                    row.put("reason", rs.getString("pick_reason"));
                    row.put("applied", rs.getBigDecimal("applied_amount"));
                    row.put("unusedReason", rs.getString("unused_reason"));
                    row.put("studentCode", rs.getString("student_code"));
                    row.put("className", rs.getString("class_name"));
                    saved.put(rs.getObject("scholarship_award_id", UUID.class), row);
                });
        List<ScholarshipFees.Award> awards = fees.awards(tenantId, listId);
        Map<UUID, ScholarshipFees.StudentFees> dues = approved ? Map.of() : fees.read(tenantId, scheme.institutionId(),
                scheme.sessionId(), awards.stream().map(ScholarshipFees.Award::profileId).toList(), false);
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO, usable = BigDecimal.ZERO;
        for (ScholarshipFees.Award award : awards) {
            Map<String, Object> facts = saved.get(award.id());
            ScholarshipFees.StudentFees due = dues.getOrDefault(award.profileId(), ScholarshipFees.StudentFees.NONE);
            BigDecimal amount = open ? amount(scheme, due) : award.computed();
            BigDecimal used = (BigDecimal) facts.get("applied");
            String reason = (String) facts.get("unusedReason");
            if (approved) {
                if (used == null) used = BigDecimal.ZERO;
                if (amount.signum() == 0) reason = "NO_FEES";
            } else {
                ScholarshipFees.Plan plan = ScholarshipFees.plan(amount, scheme.feeHeadId(), due, award.left());
                used = plan.applied();
                reason = plan.unusedReason();
            }
            total = total.add(amount);
            usable = usable.add(used);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("awardId", award.id());
            row.put("enrollmentId", award.enrollmentId());
            row.put("studentName", award.studentName());
            row.put("studentCode", facts.get("studentCode"));
            row.put("className", facts.get("className"));
            row.put("reason", facts.get("reason"));
            row.put("amount", amount);
            row.put("usable", used);
            row.put("unused", amount.subtract(used));
            row.put("unusedReason", reason);
            rows.add(row);
        }
        result.put("totalAmount", total);
        result.put("usableAmount", usable);
        result.put("unusedAmount", total.subtract(usable));
        result.put("awards", rows);
        result.put("canManage", can(tenantId, actor, MANAGE, scheme.institutionId()));
        return result;
    }

    /** Fixes the amounts and sends the list to the approvers. A second click finds the list already waiting. */
    @Transactional
    public Map<String, Object> submit(UUID tenantId, TenantPrincipal actor, UUID listId) {
        UUID schemeId = list(tenantId, listId, false).schemeId();
        authorizeManage(tenantId, actor, scheme(tenantId, schemeId, false).institutionId());
        Scheme scheme = scheme(tenantId, schemeId, true);
        AwardList list = list(tenantId, listId, true);
        requireOpen(list);
        requireActive(scheme);
        List<ScholarshipFees.Award> awards = fees.awards(tenantId, listId);
        if (awards.isEmpty()) throw empty();
        List<String> left = awards.stream().filter(ScholarshipFees.Award::left).map(ScholarshipFees.Award::studentName).toList();
        if (!left.isEmpty()) {
            throw new BusinessRuleViolationException("SCHOLARSHIP_STUDENT_LEFT",
                    "No longer in the school: " + some(left) + ". Remove them, then send the list again.", "students");
        }
        List<UUID> profiles = awards.stream().map(ScholarshipFees.Award::profileId).toList();
        refuseSecondAward(tenantId, scheme, listId, profiles);
        Map<UUID, ScholarshipFees.StudentFees> dues = fees.read(tenantId, scheme.institutionId(), scheme.sessionId(), profiles, false);
        BigDecimal total = BigDecimal.ZERO, usable = BigDecimal.ZERO;
        List<MapSqlParameterSource> amounts = new ArrayList<>();
        for (ScholarshipFees.Award award : awards) {
            ScholarshipFees.StudentFees due = dues.getOrDefault(award.profileId(), ScholarshipFees.StudentFees.NONE);
            BigDecimal amount = amount(scheme, due);
            total = total.add(amount);
            usable = usable.add(ScholarshipFees.plan(amount, scheme.feeHeadId(), due, false).applied());
            amounts.add(new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("awardId", award.id())
                    .addValue("amount", amount).addValue("actorId", actor.userAccountId()));
        }
        if (usable.signum() == 0) {
            throw new BusinessRuleViolationException("SCHOLARSHIP_NOTHING_TO_REDUCE",
                    "None of these students has an unpaid fee this scheme can reduce. Give them their fees first, or pick other students.",
                    "students");
        }
        jdbc.batchUpdate("""
            UPDATE app.scholarship_award SET computed_amount=:amount, updated_at=now(), updated_by=:actorId
             WHERE tenant_id=:tenantId AND scholarship_award_id=:awardId
            """, amounts.toArray(MapSqlParameterSource[]::new));
        ScholarshipApprovalRequests.Raised raised = approvals.raise(tenantId, scheme.institutionId(), listId,
                actor.userAccountId(), TenantContext.currentActiveRoleCode());
        jdbc.update("""
            UPDATE app.scholarship_award_list
               SET status='PENDING_APPROVAL', approval_request_id=:requestId, updated_at=now(), updated_by=:actorId
             WHERE tenant_id=:tenantId AND list_id=:listId
            """, new MapSqlParameterSource().addValue("requestId", raised.approvalRequestId())
                .addValue("actorId", actor.userAccountId()).addValue("tenantId", tenantId).addValue("listId", listId));
        record(AuditEventType.EDIT, MANAGE, ScholarshipApprovalRequests.SUBJECT, listId, scheme.institutionId(),
                Map.of("status", list.status()),
                Map.of("status", "PENDING_APPROVAL", "students", awards.size(), "totalAmount", total), awards.size());
        return Map.of("listId", listId, "status", "PENDING_APPROVAL", "approvalRequestId", raised.approvalRequestId(),
                "approvers", raised.approvers(), "students", awards.size(), "totalAmount", total);
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static BigDecimal amount(Scheme scheme, ScholarshipFees.StudentFees dues) {
        return ScholarshipFees.amount(scheme.benefitType(), scheme.benefitValue(), scheme.feeHeadId(),
                dues == null ? ScholarshipFees.StudentFees.NONE : dues);
    }

    /** Trims the reasons and refuses a student who is there twice. */
    private static Map<UUID, String> picks(PickRequest request) {
        List<Pick> students = request == null || request.students() == null ? List.of() : request.students();
        if (students.size() > MAX_STUDENTS) {
            throw new BusinessRuleViolationException("SCHOLARSHIP_LIST_TOO_LONG",
                    "A list can have " + MAX_STUDENTS + " students at most. Make a second list for the others.", "students");
        }
        Map<UUID, String> picks = new LinkedHashMap<>();
        for (Pick pick : students) {
            if (pick == null || pick.enrollmentId() == null) throw invalid("students", "Pick each student from the list.");
            String reason = pick.reason() == null ? "" : pick.reason().trim();
            if (reason.length() < 3 || reason.length() > 300) {
                throw invalid("students", "Write a short reason for each student (3 to 300 letters).");
            }
            if (picks.put(pick.enrollmentId(), reason) != null) throw twice();
        }
        return picks;
    }

    /** Checks the scheme and returns the trimmed name. */
    private String validate(UUID tenantId, UUID institutionId, SchemeRequest request) {
        String name = request.schemeName() == null ? "" : request.schemeName().trim();
        if (name.length() < 2 || name.length() > 150) throw invalid("schemeName", "Write a name (2 to 150 letters).");
        if (!"PERCENT".equals(request.benefitType()) && !"FIXED".equals(request.benefitType())) {
            throw invalid("benefitType", "Choose a percentage or a fixed amount.");
        }
        BigDecimal value = request.benefitValue();
        if (value == null || value.signum() <= 0) throw invalid("benefitValue", "Enter a number above 0.");
        if (value.stripTrailingZeros().scale() > 2) throw invalid("benefitValue", "Use at most 2 decimals.");
        if ("PERCENT".equals(request.benefitType()) && value.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw invalid("benefitValue", "A percentage cannot be above 100.");
        }
        if (value.compareTo(MAX_AMOUNT) > 0) throw invalid("benefitValue", "This amount is too big.");
        MapSqlParameterSource scope = new MapSqlParameterSource().addValue("tenantId", tenantId)
                .addValue("institutionId", institutionId).addValue("sessionId", request.academicSessionId())
                .addValue("policyId", request.feePolicyId()).addValue("feeHeadId", request.feeHeadId());
        if (request.academicSessionId() == null || !exists("""
                SELECT EXISTS (SELECT 1 FROM app.academic_session WHERE tenant_id=:tenantId AND academic_session_id=:sessionId
                   AND (institution_id IS NULL OR institution_id=:institutionId) AND status IN ('ACTIVE','PLANNED'))
                """, scope)) throw invalid("academicSessionId", "Choose an academic year that is open.");
        if (request.feePolicyId() == null || !exists("""
                SELECT EXISTS (SELECT 1 FROM app.fee_policy WHERE tenant_id=:tenantId AND fee_policy_id=:policyId
                   AND (institution_id IS NULL OR institution_id=:institutionId) AND status='PUBLISHED')
                """, scope)) throw invalid("feePolicyId", "Choose a published fee policy.");
        if (request.feeHeadId() != null && !exists("""
                SELECT EXISTS (SELECT 1 FROM app.fee_head WHERE tenant_id=:tenantId AND fee_head_id=:feeHeadId AND status='ACTIVE')
                """, scope)) throw invalid("feeHeadId", "Choose a fee item that is in use.");
        return name;
    }

    private boolean exists(String sql, MapSqlParameterSource scope) {
        return Boolean.TRUE.equals(jdbc.queryForObject(sql, scope, Boolean.class));
    }

    private static MapSqlParameterSource schemeValues(UUID tenantId, TenantPrincipal actor, SchemeRequest request, String name,
            String status) {
        return new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("policyId", request.feePolicyId())
                .addValue("sessionId", request.academicSessionId()).addValue("name", name)
                .addValue("benefitType", request.benefitType()).addValue("benefitValue", request.benefitValue())
                .addValue("feeHeadId", request.feeHeadId()).addValue("status", status).addValue("actorId", actor.userAccountId());
    }

    private Scheme scheme(UUID tenantId, UUID schemeId, boolean lock) {
        return jdbc.query("""
            SELECT scholarship_scheme_id, institution_id, academic_session_id, scheme_name, benefit_type, benefit_value,
                   fee_head_id, status, row_version
              FROM app.scholarship_scheme WHERE tenant_id=:tenantId AND scholarship_scheme_id=:id
            """ + (lock ? " FOR UPDATE" : ""), Map.of("tenantId", tenantId, "id", schemeId),
                (rs, n) -> new Scheme(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                        rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getObject(7, UUID.class), rs.getString(8), rs.getInt(9)))
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Scholarship scheme not found."));
    }

    private AwardList list(UUID tenantId, UUID listId, boolean lock) {
        return jdbc.query("SELECT list_id, scholarship_scheme_id, status FROM app.scholarship_award_list "
                + "WHERE tenant_id=:tenantId AND list_id=:id" + (lock ? " FOR UPDATE" : ""), Map.of("tenantId", tenantId, "id", listId),
                (rs, n) -> new AwardList(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)))
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Scholarship list not found."));
    }

    private static void requireActive(Scheme scheme) {
        if ("ACTIVE".equals(scheme.status())) return;
        throw new BusinessRuleViolationException("SCHOLARSHIP_SCHEME_NOT_ACTIVE", "RETIRED".equals(scheme.status())
                ? "This scheme is closed. Choose a scheme that is in use." : "Start using this scheme first.");
    }

    private static void requireOpen(AwardList list) {
        if (List.of("DRAFT", "REJECTED").contains(list.status())) return;
        throw new BusinessRuleViolationException("INVALID_STATUS_CHANGE", "APPROVED".equals(list.status())
                ? "This list is already approved." : "This list is already waiting for approval.");
    }

    private void authorizeManage(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), MANAGE,
                RbacScope.institution(institutionId), RbacTarget.NONE);
    }

    private void authorizeRead(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        if (!can(tenantId, actor, "LEDGER_VIEW", institutionId) && !can(tenantId, actor, MANAGE, institutionId)
                && !can(tenantId, actor, "SCHOLARSHIP_LIST_APPROVE", institutionId)) {
            throw new UnauthorizedException("You cannot see the scholarships of this school or college.");
        }
    }

    private boolean can(UUID tenantId, TenantPrincipal actor, String action, UUID institutionId) {
        return permissions.can(new RbacPrincipal(tenantId, actor.userAccountId()), action,
                RbacScope.institution(institutionId), RbacTarget.NONE).allowed();
    }

    private Map<String, Object> completed(UUID tenantId, TenantPrincipal actor, UUID claimId, Map<String, Object> response) {
        if (claimId != null) idempotency.complete(tenantId, actor.userAccountId(), claimId, 201, response);
        return response;
    }

    private void record(AuditEventType type, String action, String entity, UUID id, UUID institutionId,
            Map<String, Object> before, Map<String, Object> after, int count) {
        audit.record(new AuditEntry(type, action, entity, id, institutionId, before, after, count, "F", "SUCCESS"));
    }

    private static Map<String, Object> schemeFacts(String benefitType, BigDecimal benefitValue, String status) {
        return Map.of("benefitType", benefitType, "benefitValue", benefitValue, "status", status);
    }

    private static String some(List<String> names) {
        return names.size() <= 5 ? String.join(", ", names)
                : String.join(", ", names.subList(0, 5)) + " and " + (names.size() - 5) + " more";
    }

    private static BusinessRuleViolationException invalid(String field, String message) {
        return new BusinessRuleViolationException("SCHOLARSHIP_INVALID", message, field);
    }

    private static BusinessRuleViolationException twice() {
        return new BusinessRuleViolationException("SCHOLARSHIP_STUDENT_TWICE", "The same student is in the list twice.", "students");
    }

    private static BusinessRuleViolationException empty() {
        return new BusinessRuleViolationException("SCHOLARSHIP_LIST_EMPTY", "Pick at least one student.", "students");
    }

    private static DuplicateResourceException nameTaken() {
        return new DuplicateResourceException("This year already has a scheme with this name.", "schemeName");
    }
}
