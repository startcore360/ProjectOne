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
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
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
public class FeeSetupService {
    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final AuditLogService audit;
    private final FeeAssignmentService assignments;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> institutions(UUID tenantId, TenantPrincipal actor) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
            SELECT institution_id AS "institutionId", institution_name AS name,
                   institution_type AS "institutionType"
              FROM app.institution
             WHERE tenant_id=:tenantId AND status='ACTIVE'
             ORDER BY institution_name
            """, Map.of("tenantId", tenantId));
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        return rows.stream().filter(row -> permissions.can(principal, "FEE_STRUCTURE_CREATE",
                RbacScope.institution((UUID) row.get("institutionId")), RbacTarget.NONE).allowed()).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> options(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        authorize(actor, tenantId, institutionId);
        Map<String, Object> institution = jdbc.query("""
            SELECT institution_name AS name, institution_type AS "institutionType"
              FROM app.institution
             WHERE tenant_id=:tenantId AND institution_id=:institutionId AND status='ACTIVE'
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId),
            rs -> rs.next() ? Map.of("name", rs.getString("name"), "institutionType", rs.getString("institutionType")) : null);
        if (institution == null) throw new ResourceNotFoundException("Institution not found or unavailable.");
        List<Map<String, Object>> sessions = jdbc.queryForList("""
            SELECT academic_session_id AS id, session_label AS name, start_date AS "startDate",
                   end_date AS "endDate", status
              FROM app.academic_session
             WHERE tenant_id=:tenantId AND (institution_id IS NULL OR institution_id=:institutionId)
               AND status IN ('ACTIVE','PLANNED')
             ORDER BY start_date DESC
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId));
        List<Map<String, Object>> heads = jdbc.queryForList("""
            SELECT fee_head_id AS id, fee_head_name AS name, category
              FROM app.fee_head WHERE tenant_id=:tenantId AND status='ACTIVE'
             ORDER BY fee_head_name
            """, Map.of("tenantId", tenantId));
        List<Map<String, Object>> policies = policies(tenantId, institutionId);
        List<Map<String, Object>> policyHeadRules = jdbc.queryForList("""
            SELECT fhr.fee_policy_id AS "feePolicyId", fhr.fee_head_id AS "feeHeadId",
                   fh.fee_head_name AS "feeHeadName", fhr.min_amount AS "minAmount",
                   fhr.max_amount AS "maxAmount", fhr.proration_mode AS "prorationMode"
              FROM app.fee_head_rule fhr
              JOIN app.fee_policy fp
                ON fp.tenant_id=fhr.tenant_id AND fp.fee_policy_id=fhr.fee_policy_id
              JOIN app.fee_head fh
                ON fh.tenant_id=fhr.tenant_id AND fh.fee_head_id=fhr.fee_head_id
             WHERE fhr.tenant_id=:tenantId AND fp.institution_id=:institutionId
               AND fp.status='PUBLISHED' AND fh.status='ACTIVE'
             ORDER BY fp.version_no DESC, fh.fee_head_name
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId));
        Map<String, Object> result = new java.util.HashMap<>();
        result.put("institution", institution);
        result.put("academicYears", sessions);
        result.put("feeHeads", heads);
        result.put("feePolicies", policies);
        result.put("feeHeadRules", policyHeadRules);
        if ("SCHOOL".equals(institution.get("institutionType"))) {
            result.put("classes", jdbc.queryForList("""
                SELECT class_id AS id, class_name AS name
                  FROM app.school_class
                 WHERE tenant_id=:tenantId AND institution_id=:institutionId AND status='ACTIVE'
                 ORDER BY display_order, class_name
                """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId)));
        } else {
            result.put("programs", jdbc.queryForList("""
                SELECT program_id AS id, program_name AS name
                  FROM app.program
                 WHERE tenant_id=:tenantId AND institution_id=:institutionId AND status='ACTIVE'
                 ORDER BY program_name
                """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId)));
            result.put("programYears", jdbc.queryForList("""
                SELECT py.program_year_id AS id, py.program_id AS "programId",
                       p.program_name AS "programName", py.label AS name
                  FROM app.program_year py
                  JOIN app.program p ON p.tenant_id=py.tenant_id AND p.program_id=py.program_id
                 WHERE py.tenant_id=:tenantId AND py.institution_id=:institutionId
                 ORDER BY p.program_name, py.year_number
                """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId)));
            result.put("semesters", jdbc.queryForList("""
                SELECT sem.semester_id AS id, py.program_id AS "programId",
                       sem.program_year_id AS "programYearId", p.program_name AS "programName",
                       py.label AS "programYearName", sem.label AS name
                  FROM app.semester sem
                  JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.program_year_id=sem.program_year_id
                  JOIN app.program p ON p.tenant_id=py.tenant_id AND p.program_id=py.program_id
                 WHERE sem.tenant_id=:tenantId AND sem.institution_id=:institutionId
                 ORDER BY p.program_name, py.year_number, sem.semester_number
                """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId)));
        }
        return result;
    }

    @Transactional
    public Map<String, Object> createHead(UUID tenantId, TenantPrincipal actor, FeeHeadRequest request) {
        UUID institutionId = requiredInstitution(request.institutionId());
        authorize(actor, tenantId, institutionId, "FEE_POLICY_SET");
        String name = cleanName(request.name(), 100, "Fee head");
        String category = request.category() == null || request.category().isBlank() ? "ACADEMIC" : request.category().trim().toUpperCase();
        if (!List.of("ACADEMIC", "HOSTEL", "MESS", "TRANSPORT", "LIBRARY", "APPLICATION", "OTHER").contains(category)) {
            throw new BusinessRuleViolationException("FEE_HEAD_CATEGORY_INVALID", "Choose a valid fee-head category.");
        }
        Integer exists = jdbc.queryForObject("""
            SELECT COUNT(*) FROM app.fee_head
             WHERE tenant_id=:tenantId AND lower(fee_head_name)=lower(:name)
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("name", name), Integer.class);
        if (exists != null && exists > 0) throw new BusinessRuleViolationException("FEE_HEAD_NAME_EXISTS", "A fee head with this name already exists.");
        String baseCode = name.toUpperCase().replaceAll("[^A-Z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (baseCode.length() < 2) baseCode = "FEE_HEAD";
        baseCode = baseCode.substring(0, Math.min(24, baseCode.length()));
        String code = baseCode;
        int suffix = 2;
        while (Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM app.fee_head WHERE tenant_id=:tenantId AND fee_head_code=:code)
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("code", code), Boolean.class))) {
            String tail = "_" + suffix++;
            code = baseCode.substring(0, Math.min(baseCode.length(), 30-tail.length())) + tail;
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO app.fee_head (tenant_id, fee_head_id, fee_head_code, fee_head_name, category, status, created_by, updated_by)
            VALUES (:tenantId, :id, :code, :name, :category, 'ACTIVE', :actorId, :actorId)
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("id", id)
                .addValue("code", code).addValue("name", name).addValue("category", category)
                .addValue("actorId", actor.userAccountId()));
        List<UUID> policyIds = jdbc.query("""
            SELECT fee_policy_id FROM app.fee_policy
             WHERE tenant_id=:tenantId AND institution_id=:institutionId AND status='PUBLISHED'
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId),
            (rs, rowNum) -> rs.getObject(1, UUID.class));
        for (UUID policyId : policyIds) addHeadRule(tenantId, policyId, id, actor.userAccountId());
        audit.record(AuditEventType.CREATE, null, actor.userAccountId().toString(), tenantId.toString(), "Fee head " + name + " created.");
        return Map.of("id", id, "name", name, "category", category);
    }

    @Transactional
    public Map<String, Object> createPolicy(UUID tenantId, TenantPrincipal actor, FeePolicyRequest request) {
        UUID institutionId = requiredInstitution(request.institutionId());
        authorize(actor, tenantId, institutionId, "FEE_POLICY_SET");
        String name = cleanName(request.name(), 100, "Fee policy");
        LocalDate effectiveFrom = request.effectiveFrom() == null ? LocalDate.now() : request.effectiveFrom();
        UUID id = UUID.randomUUID();
        Integer next = jdbc.queryForObject("""
            SELECT COALESCE(MAX(version_no),0)+1 FROM app.fee_policy
             WHERE tenant_id=:tenantId AND institution_id=:institutionId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId), Integer.class);
        jdbc.update("""
            INSERT INTO app.fee_policy
              (tenant_id, fee_policy_id, policy_name, owner_kind, institution_id, version_no,
               status, published_by, published_at, penalty_policy_note, effective_from, created_by, updated_by)
            VALUES (:tenantId, :id, :name, 'PRINCIPAL', :institutionId, :version,
                    'PUBLISHED', :actorId, now(), :note, :effectiveFrom, :actorId, :actorId)
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("id", id)
                .addValue("name", name).addValue("institutionId", institutionId).addValue("version", next)
                .addValue("actorId", actor.userAccountId()).addValue("note", safeNote(request.penaltyPolicyNote()))
                .addValue("effectiveFrom", effectiveFrom));
        List<UUID> existingHeads = jdbc.query("""
            SELECT fee_head_id FROM app.fee_head WHERE tenant_id=:tenantId AND status='ACTIVE'
            """, Map.of("tenantId", tenantId), (rs, rowNum) -> rs.getObject(1, UUID.class));
        for (UUID headId : existingHeads) addHeadRule(tenantId, id, headId, actor.userAccountId());
        audit.record(AuditEventType.CREATE, null, actor.userAccountId().toString(), tenantId.toString(), "Fee policy " + name + " created.");
        return Map.of("id", id, "name", name, "status", "PUBLISHED", "versionNo", next);
    }

    @Transactional
    public Map<String, Object> createStandardPolicy(UUID tenantId, TenantPrincipal actor, StandardPolicyRequest request) {
        UUID institutionId = requiredInstitution(request.institutionId());
        authorize(actor, tenantId, institutionId, "FEE_POLICY_SET");
        List<Map<String, Object>> existing = policies(tenantId, institutionId);
        if (!existing.isEmpty()) {
            Map<String, Object> first = existing.get(0);
            return Map.of("id", first.get("id"), "name", first.get("name"), "status", first.get("status"), "created", false);
        }
        UUID policyId = UUID.randomUUID();
        Integer version = jdbc.queryForObject("""
            SELECT COALESCE(MAX(version_no),0)+1 FROM app.fee_policy
             WHERE tenant_id=:tenantId AND institution_id=:institutionId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId), Integer.class);
        Boolean standardNameExists = jdbc.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM app.fee_policy
                           WHERE tenant_id=:tenantId AND institution_id=:institutionId
                             AND lower(policy_name)=lower('Standard fee policy'))
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId), Boolean.class);
        String standardName = Boolean.TRUE.equals(standardNameExists)
                ? "Standard fee policy " + version : "Standard fee policy";
        jdbc.update("""
            INSERT INTO app.fee_policy
              (tenant_id, fee_policy_id, policy_name, owner_kind, institution_id, version_no,
               status, published_by, published_at, penalty_policy_note, effective_from, created_by, updated_by)
            VALUES (:tenantId, :id, :policyName, 'PRINCIPAL', :institutionId, :version,
                    'PUBLISHED', :actorId, now(),
                    'Full instalments only. No partial payments, refunds or tax handling in this phase. Late fees are configured separately.',
                    :effectiveFrom, :actorId, :actorId)
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("id", policyId)
                .addValue("policyName", standardName).addValue("institutionId", institutionId).addValue("version", version)
                .addValue("actorId", actor.userAccountId())
                .addValue("effectiveFrom", request.effectiveFrom() == null ? LocalDate.now() : request.effectiveFrom()));
        String[][] standardHeads = {
            {"TUITION", "Tuition", "ACADEMIC"},
            {"DEVELOPMENT", "Development", "ACADEMIC"},
            {"LIBRARY", "Library", "ACADEMIC"},
            {"EXAMINATION", "Examination", "ACADEMIC"}
        };
        for (String[] head : standardHeads) {
            UUID headId = jdbc.query("""
                SELECT fee_head_id FROM app.fee_head
                 WHERE tenant_id=:tenantId AND fee_head_code=:code
                """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("code", head[0]),
                rs -> rs.next() ? rs.getObject(1, UUID.class) : null);
            if (headId == null) {
                headId = UUID.randomUUID();
                jdbc.update("""
                    INSERT INTO app.fee_head (tenant_id, fee_head_id, fee_head_code, fee_head_name, category, status, created_by, updated_by)
                    VALUES (:tenantId, :id, :code, :name, :category, 'ACTIVE', :actorId, :actorId)
                    """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("id", headId)
                        .addValue("code", head[0]).addValue("name", head[1]).addValue("category", head[2])
                        .addValue("actorId", actor.userAccountId()));
            } else {
                jdbc.update("""
                    UPDATE app.fee_head SET status='ACTIVE', updated_at=now(), updated_by=:actorId
                     WHERE tenant_id=:tenantId AND fee_head_id=:headId
                    """, new MapSqlParameterSource().addValue("tenantId", tenantId)
                        .addValue("headId", headId).addValue("actorId", actor.userAccountId()));
            }
            jdbc.update("""
                INSERT INTO app.fee_head_rule
                  (tenant_id, fee_head_rule_id, fee_policy_id, fee_head_id, min_amount, max_amount, proration_mode, created_by, updated_by)
                VALUES (:tenantId, :ruleId, :policyId, :headId, 0, 99999999.99, 'FULL', :actorId, :actorId)
                """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("ruleId", UUID.randomUUID())
                    .addValue("policyId", policyId).addValue("headId", headId).addValue("actorId", actor.userAccountId()));
        }
        audit.record(AuditEventType.CREATE, null, actor.userAccountId().toString(), tenantId.toString(),
                "Standard fee policy and four standard fee heads created.");
        return Map.of("id", policyId, "name", standardName, "status", "PUBLISHED", "created", true);
    }

    @Transactional
    public Map<String, Object> updatePolicy(UUID tenantId, TenantPrincipal actor, UUID policyId, FeePolicyRequest request) {
        UUID institutionId = requiredInstitution(request.institutionId());
        authorize(actor, tenantId, institutionId, "FEE_POLICY_SET");
        String name = cleanName(request.name(), 100, "Fee policy");
        int changed = jdbc.update("""
            UPDATE app.fee_policy
               SET policy_name=:name, penalty_policy_note=:note, effective_from=:effectiveFrom,
                   updated_at=now(), updated_by=:actorId
             WHERE tenant_id=:tenantId AND fee_policy_id=:policyId AND institution_id=:institutionId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("policyId", policyId)
                .addValue("institutionId", institutionId).addValue("name", name)
                .addValue("note", safeNote(request.penaltyPolicyNote()))
                .addValue("effectiveFrom", request.effectiveFrom() == null ? LocalDate.now() : request.effectiveFrom())
                .addValue("actorId", actor.userAccountId()));
        if (changed == 0) throw new ResourceNotFoundException("Fee policy not found for this institution.");
        if (request.headRules() != null) {
            java.util.Set<UUID> updatedHeads = new java.util.HashSet<>();
            for (FeeHeadRuleUpdate rule : request.headRules()) {
                if (rule == null || rule.feeHeadId() == null || rule.minAmount() == null || rule.maxAmount() == null
                        || rule.minAmount().signum() < 0 || rule.maxAmount().compareTo(rule.minAmount()) < 0) {
                    throw new BusinessRuleViolationException("FEE_POLICY_RULE_INVALID",
                            "Each fee head needs a non-negative minimum and a maximum not lower than the minimum.");
                }
                if (!updatedHeads.add(rule.feeHeadId())) {
                    throw new BusinessRuleViolationException("FEE_POLICY_RULE_DUPLICATE",
                            "A fee head can appear only once in a policy.");
                }
                String mode = rule.prorationMode() == null ? "FULL" : rule.prorationMode().trim().toUpperCase();
                if (!List.of("FULL", "PRO_RATA").contains(mode)) {
                    throw new BusinessRuleViolationException("FEE_POLICY_PRORATION_INVALID",
                            "Choose Full or Pro-rata for each fee head.");
                }
                int ruleChanged = jdbc.update("""
                    UPDATE app.fee_head_rule
                       SET min_amount=:minAmount, max_amount=:maxAmount, proration_mode=:mode,
                           updated_at=now(), updated_by=:actorId
                     WHERE tenant_id=:tenantId AND fee_policy_id=:policyId AND fee_head_id=:headId
                    """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("policyId", policyId)
                        .addValue("headId", rule.feeHeadId()).addValue("minAmount", rule.minAmount())
                        .addValue("maxAmount", rule.maxAmount()).addValue("mode", mode)
                        .addValue("actorId", actor.userAccountId()));
                if (ruleChanged == 0) {
                    throw new BusinessRuleViolationException("FEE_POLICY_HEAD_NOT_INCLUDED",
                            "One of the selected fee heads is not included in this policy. Refresh the policy and try again.");
                }
            }
        }
        audit.record(AuditEventType.EDIT, null, actor.userAccountId().toString(), tenantId.toString(), "Fee policy " + name + " updated.");
        return Map.of("id", policyId, "name", name, "status", "UPDATED");
    }

    @Transactional(readOnly = true)
    public Map<String, Object> previewAssignment(UUID tenantId, TenantPrincipal actor, UUID structureId) {
        Map<String, Object> scope = structureScope(tenantId, actor, structureId);
        long count = eligibleCount(tenantId, structureId, scope);
        BigDecimal total = jdbc.queryForObject("""
            SELECT COALESCE(SUM(amount),0) FROM app.fee_structure_line
             WHERE tenant_id=:tenantId AND fee_structure_id=:structureId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("structureId", structureId), BigDecimal.class);
        Integer installments = jdbc.queryForObject("""
            SELECT COUNT(*) FROM app.fee_structure_installment
             WHERE tenant_id=:tenantId AND fee_structure_id=:structureId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("structureId", structureId), Integer.class);
        return Map.of("eligibleStudents", count, "totalPerStudent", total == null ? BigDecimal.ZERO : total,
                "installmentCount", installments == null ? 0 : installments, "status", scope.get("status"));
    }

    @Transactional
    public Map<String, Object> assignAll(UUID tenantId, TenantPrincipal actor, UUID structureId) {
        Map<String, Object> scope = structureScope(tenantId, actor, structureId);
        if (!"LIVE".equals(scope.get("status"))) {
            throw new BusinessRuleViolationException("FEE_STRUCTURE_NOT_LIVE", "Only an approved fee structure can be assigned.");
        }
        List<UUID> ids = eligibleEnrollmentIds(tenantId, structureId, scope);
        int assigned = 0, invoices = 0;
        for (int from=0; from<ids.size(); from+=500) {
            List<UUID> batch = ids.subList(from, Math.min(from+500, ids.size()));
            Map<String,Object> result = assignments.assign(tenantId, actor, structureId, new FeeAssignmentService.FeeAssignmentRequest(batch));
            assigned += ((Number) result.get("enrollmentsAssigned")).intValue();
            invoices += ((Number) result.get("invoicesCreated")).intValue();
        }
        return Map.of("eligibleStudents", ids.size(), "enrollmentsAssigned", assigned,
                "invoicesCreated", invoices, "idempotent", true,
                "message", "Fee assignments checked. Existing assignments and invoices were left unchanged.");
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> dailyReport(UUID tenantId, TenantPrincipal actor, UUID institutionId,
            LocalDate from, LocalDate to) {
        authorizeLedger(actor, tenantId, institutionId, "DAILY_COLLECTION_REPORT_VIEW");
        LocalDate start = from == null ? LocalDate.now().withDayOfMonth(1) : from;
        LocalDate end = to == null ? LocalDate.now() : to;
        if (end.isBefore(start)) throw new IllegalArgumentException("End date must be on or after start date.");
        return jdbc.queryForList("""
            SELECT collection_date AS day, payment_method AS method, class_or_program AS "classOrProgram",
                   SUM(collected_amount) AS amount, COUNT(*) AS allocations
              FROM app.v_fee_collection_detail
             WHERE tenant_id=:tenantId AND institution_id=:institutionId
               AND collection_date BETWEEN :fromDate AND :toDate
             GROUP BY collection_date, payment_method, class_or_program
             ORDER BY collection_date DESC, payment_method, class_or_program
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId)
                .addValue("fromDate", start).addValue("toDate", end));
    }

    public String dailyReportCsv(UUID tenantId, TenantPrincipal actor, UUID institutionId, LocalDate from, LocalDate to) {
        List<Map<String, Object>> rows = dailyReport(tenantId, actor, institutionId, from, to);
        StringBuilder csv = new StringBuilder("Day,Method,Class or program,Amount (INR),Allocations\r\n");
        for (Map<String,Object> row : rows) {
            csv.append(csv(row.get("day"))).append(',').append(csv(row.get("method"))).append(',')
                .append(csv(row.get("classOrProgram"))).append(',').append(csv(row.get("amount"))).append(',')
                .append(csv(row.get("allocations"))).append("\r\n");
        }
        return csv.toString();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> dues(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        authorizeLedger(actor, tenantId, institutionId, "LEDGER_VIEW");
        return jdbc.queryForList("""
            SELECT student_name AS "studentName", student_code AS "studentCode",
                   class_or_program AS "classOrProgram", program_year AS "programYear",
                   semester, installment_no AS "installmentNumber", due_date AS "dueDate",
                   outstanding_amount AS "outstandingAmount", status
              FROM app.v_fee_dues_detail
             WHERE tenant_id=:tenantId AND institution_id=:institutionId
             ORDER BY CASE WHEN due_date<CURRENT_DATE THEN 0 ELSE 1 END, due_date, student_name
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId));
    }

    private Map<String,Object> structureScope(UUID tenantId, TenantPrincipal actor, UUID structureId) {
        Map<String,Object> row = jdbc.query("""
            SELECT institution_id AS "institutionId", academic_session_id AS "sessionId",
                   program_year_id AS "programYearId", class_id AS "classId",
                   semester_id AS "semesterId", applies_from_date AS "appliesFrom", status
              FROM app.fee_structure
             WHERE tenant_id=:tenantId AND fee_structure_id=:structureId
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("structureId", structureId), rs -> {
                if (!rs.next()) return null;
                Map<String,Object> m = new java.util.HashMap<>();
                m.put("institutionId", rs.getObject("institutionId", UUID.class));
                m.put("sessionId", rs.getObject("sessionId", UUID.class));
                m.put("programYearId", rs.getObject("programYearId", UUID.class));
                m.put("classId", rs.getObject("classId", UUID.class));
                m.put("semesterId", rs.getObject("semesterId", UUID.class));
                m.put("appliesFrom", rs.getDate("appliesFrom") == null ? LocalDate.now() : rs.getDate("appliesFrom").toLocalDate());
                m.put("status", rs.getString("status"));
                return m;
            });
        if (row == null) throw new ResourceNotFoundException("Fee structure not found.");
        authorize(actor, tenantId, (UUID) row.get("institutionId"));
        return row;
    }

    private long eligibleCount(UUID tenantId, UUID structureId, Map<String,Object> scope) {
        Long count = jdbc.queryForObject(eligibleSql("COUNT(*)"), params(tenantId, structureId, scope), Long.class);
        return count == null ? 0 : count;
    }

    private List<UUID> eligibleEnrollmentIds(UUID tenantId, UUID structureId, Map<String,Object> scope) {
        return jdbc.query(eligibleSql("e.enrollment_id"), params(tenantId, structureId, scope),
                (rs, n) -> rs.getObject(1, UUID.class));
    }

    static String eligibleSql(String projection) {
        return """
            SELECT %s
              FROM app.student_enrollment e
              JOIN app.section s ON s.tenant_id=e.tenant_id AND s.section_id=e.section_id
              LEFT JOIN app.semester sem ON sem.tenant_id=s.tenant_id AND sem.semester_id=s.semester_id
             WHERE e.tenant_id=:tenantId AND e.institution_id=:institutionId
               AND e.academic_session_id=:sessionId AND e.outcome='IN_PROGRESS'
               AND (e.ended_on IS NULL OR e.ended_on>=:effectiveFrom)
               AND s.status='ACTIVE'
               AND ((CAST(:classId AS uuid) IS NOT NULL AND s.class_id=:classId)
                 OR (CAST(:programYearId AS uuid) IS NOT NULL AND sem.program_year_id=:programYearId)
                 OR (CAST(:semesterId AS uuid) IS NOT NULL AND sem.semester_id=:semesterId))
               AND NOT EXISTS (
                    SELECT 1 FROM app.fee_assignment existing
                     WHERE existing.tenant_id=e.tenant_id
                       AND existing.enrollment_id=e.enrollment_id
                       AND existing.fee_structure_id=:structureId
                       AND existing.status='ACTIVE'
               )
             %s
            """.formatted(projection, "COUNT(*)".equals(projection) ? "" : "ORDER BY e.enrollment_id");
    }

    private MapSqlParameterSource params(UUID tenantId, UUID structureId, Map<String,Object> scope) {
        return new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("structureId", structureId)
            .addValue("institutionId", scope.get("institutionId")).addValue("sessionId", scope.get("sessionId"))
            .addValue("classId", scope.get("classId")).addValue("programYearId", scope.get("programYearId"))
            .addValue("semesterId", scope.get("semesterId")).addValue("effectiveFrom", scope.get("appliesFrom"));
    }

    private List<Map<String,Object>> policies(UUID tenantId, UUID institutionId) {
        return jdbc.queryForList("""
            SELECT fee_policy_id AS id, policy_name AS name, status, version_no AS "versionNo",
                   effective_from AS "effectiveFrom", penalty_policy_note AS "penaltyPolicyNote"
              FROM app.fee_policy
             WHERE tenant_id=:tenantId AND institution_id=:institutionId AND status='PUBLISHED'
             ORDER BY version_no DESC
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("institutionId", institutionId));
    }

    private void authorize(TenantPrincipal actor, UUID tenantId, UUID institutionId) {
        authorize(actor, tenantId, institutionId, "FEE_STRUCTURE_CREATE");
    }

    private void authorize(TenantPrincipal actor, UUID tenantId, UUID institutionId, String action) {
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()),
                action, RbacScope.institution(institutionId), RbacTarget.NONE);
    }

    private void authorizeLedger(TenantPrincipal actor, UUID tenantId, UUID institutionId, String action) {
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()),
                action, RbacScope.institution(institutionId), RbacTarget.NONE);
    }

    private void addHeadRule(UUID tenantId, UUID policyId, UUID headId, UUID actorId) {
        jdbc.update("""
            INSERT INTO app.fee_head_rule
              (tenant_id, fee_head_rule_id, fee_policy_id, fee_head_id, min_amount, max_amount,
               proration_mode, created_by, updated_by)
            VALUES (:tenantId, :ruleId, :policyId, :headId, 0, 99999999.99, 'FULL', :actorId, :actorId)
            """, new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("ruleId", UUID.randomUUID())
                .addValue("policyId", policyId).addValue("headId", headId).addValue("actorId", actorId));
    }

    private static UUID requiredInstitution(UUID id) {
        if (id == null) throw new IllegalArgumentException("Choose an institution.");
        return id;
    }

    private static String cleanName(String value, int max, String label) {
        if (value == null || value.trim().length()<2 || value.trim().length()>max)
            throw new IllegalArgumentException(label + " name must contain 2–" + max + " characters.");
        return value.trim();
    }

    private static String safeNote(String value) {
        if (value == null || value.isBlank()) return null;
        if (value.trim().length()>2000) throw new IllegalArgumentException("Policy note must be 2,000 characters or fewer.");
        return value.trim();
    }

    private static String csv(Object value) {
        String s = value == null ? "" : value.toString();
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    public record FeeHeadRequest(UUID institutionId, String name, String category) {}
    public record FeePolicyRequest(UUID institutionId, String name, LocalDate effectiveFrom, String penaltyPolicyNote,
                                   List<FeeHeadRuleUpdate> headRules) {
        public FeePolicyRequest(UUID institutionId, String name, LocalDate effectiveFrom, String penaltyPolicyNote) {
            this(institutionId, name, effectiveFrom, penaltyPolicyNote, null);
        }
    }
    public record FeeHeadRuleUpdate(UUID feeHeadId, BigDecimal minAmount, BigDecimal maxAmount, String prorationMode) {}
    public record StandardPolicyRequest(UUID institutionId, LocalDate effectiveFrom) {}
}
