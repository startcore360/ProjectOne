package com.edu360.api.academic;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportCardService {
    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.edu360.api.student.TeacherSectionAccess teacherAccess;

    public ReportCardService(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    /** Report cards of one institution, newest session first, so staff pick one instead of typing a reference. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), "RESULT_VIEW",
                RbacScope.institution(institutionId), RbacTarget.NONE);
        StringBuilder where = new StringBuilder();
        java.util.ArrayList<Object> args = new java.util.ArrayList<>();
        args.add(tenantId);
        args.add(institutionId);
        if (teacherAccess != null && teacherAccess.isRestricted()) {
            Set<UUID> sections = teacherAccess.listableSections(tenantId, actor.userAccountId());
            if (sections.isEmpty()) return List.of();
            where.append(" AND EXISTS (SELECT 1 FROM app.student_enrollment e WHERE e.tenant_id=rc.tenant_id"
                    + " AND e.student_profile_id=rc.student_profile_id AND e.academic_session_id=rc.academic_session_id"
                    + " AND e.section_id = ANY (?))");
            args.add(sections.toArray(new UUID[0]));
        }
        return jdbc.queryForList("""
                SELECT rc.report_card_id, sp.full_name, sp.student_code, asess.session_label AS academic_session_label,
                       sm.label AS semester_label, rc.grade_letter, rc.status
                  FROM app.report_card rc
                  JOIN app.student_profile sp ON sp.tenant_id=rc.tenant_id AND sp.student_profile_id=rc.student_profile_id
                  JOIN app.academic_session asess ON asess.tenant_id=rc.tenant_id AND asess.academic_session_id=rc.academic_session_id
                  LEFT JOIN app.semester sm ON sm.tenant_id=rc.tenant_id AND sm.semester_id=rc.semester_id
                 WHERE rc.tenant_id=? AND rc.institution_id=?
                """ + where + " ORDER BY asess.session_label DESC, sp.full_name LIMIT 500", args.toArray());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> get(UUID tenantId, TenantPrincipal actor, UUID reportCardId) {
        Map<String, Object> card;
        try {
            card = jdbc.queryForMap("""
                    SELECT rc.report_card_id, rc.institution_id, rc.student_profile_id, sp.full_name,
                           sp.student_code, rc.academic_session_id, rc.semester_id, asess.session_label AS academic_session_label,
                           sm.label AS semester_label, rc.sgpa, rc.cgpa,
                           rc.total_credits, rc.grade_letter, rc.verification_hash, rc.status, rc.published_at
                      FROM app.report_card rc JOIN app.student_profile sp
                        ON sp.tenant_id = rc.tenant_id AND sp.student_profile_id = rc.student_profile_id
                      JOIN app.academic_session asess
                        ON asess.tenant_id=rc.tenant_id AND asess.academic_session_id=rc.academic_session_id
                      LEFT JOIN app.semester sm
                        ON sm.tenant_id=rc.tenant_id AND sm.semester_id=rc.semester_id
                     WHERE rc.tenant_id = ? AND rc.report_card_id = ?
                    """, tenantId, reportCardId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Report card not found.");
        }
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        RbacScope scope = RbacScope.institution((UUID) card.get("institution_id"));
        if (!permissions.can(principal, "RESULT_VIEW", scope, RbacTarget.NONE).allowed()
                && !permissions.can(principal, "RESULT_VIEW_OWN", scope, RbacTarget.NONE).allowed()) {
            permissions.authorize(principal, "RESULT_VIEW", scope, RbacTarget.NONE);
        }
        return card;
    }

    @Transactional
    public Map<String, Object> publish(UUID tenantId, TenantPrincipal actor, UUID reportCardId) {
        Map<String, Object> card;
        try {
            card = jdbc.queryForMap("SELECT institution_id, status FROM app.report_card WHERE tenant_id = ? AND report_card_id = ?",
                    tenantId, reportCardId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResourceNotFoundException("Report card not found.");
        }
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), "RESULT_PUBLISH",
                RbacScope.institution((UUID) card.get("institution_id")), RbacTarget.NONE);
        if ("PUBLISHED".equals(card.get("status"))) return get(tenantId, actor, reportCardId);
        try {
            jdbc.update("""
                    UPDATE app.report_card SET status = 'PUBLISHED', updated_at = now(),
                           updated_by = ?, row_version = row_version + 1
                     WHERE tenant_id = ? AND report_card_id = ?
                    """, actor.userAccountId(), tenantId, reportCardId);
        } catch (DataAccessException ex) {
            String message = ex.getMostSpecificCause() == null ? ex.getMessage() : ex.getMostSpecificCause().getMessage();
            if (message != null && message.contains("PUBLISH_GATE_BLOCKED_FEE_BALANCE_UNAVAILABLE")) {
                throw new BusinessRuleViolationException("PUBLISH_GATE_BLOCKED_FEE_BALANCE_UNAVAILABLE",
                        "We could not confirm the student's fee balance, so the result was not published. Try again when fee records are available, or contact the finance office.");
            }
            if (message != null && message.contains("PUBLISH_GATE_BLOCKED_FEE_DUES")) {
                throw new BusinessRuleViolationException("PUBLISH_GATE_BLOCKED_FEE_DUES",
                        "The result was not published because fees are still due. Contact the finance office to confirm payment.");
            }
            if (message != null && message.contains("PUBLISH_GATE_BLOCKED_MODERATION")) {
                throw new BusinessRuleViolationException("PUBLISH_GATE_BLOCKED_MODERATION",
                        "The result was not published because some marks still need approval. Ask the examination office to complete moderation.");
            }
            if (message != null && message.contains("TERM_LOCKED")) {
                throw new BusinessRuleViolationException("TERM_LOCKED", "The academic term is locked. Ask the Registrar or academic administrator to review the lock.");
            }
            throw ex;
        }
        return get(tenantId, actor, reportCardId);
    }
}
