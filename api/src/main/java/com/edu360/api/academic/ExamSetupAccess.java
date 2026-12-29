package com.edu360.api.academic;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.selfservice.InAppNotifier;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Permission scope, tenant type and the Principal's notice, shared by exam rules, exam patterns and university exams.
 *
 * <p>Writing is checked where {@link PermissionEvaluatorService#targetScope} puts the caller for the record. Reading is
 * also allowed at the caller's own scope, so a department role with EXAM_VIEW can see the rules of its institution.
 */
@Component
public class ExamSetupAccess {
    private static final Logger log = LoggerFactory.getLogger(ExamSetupAccess.class);
    static final String UNIVERSITY = "UNIVERSITY_GROUP";

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private InAppNotifier notifier;

    public ExamSetupAccess(JdbcTemplate jdbc, PermissionEvaluatorService permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    @Autowired(required = false)
    public void setInAppNotifier(InAppNotifier notifier) { this.notifier = notifier; }

    private RbacScope writeScope(RbacPrincipal caller, UUID institutionId) {
        return Objects.requireNonNullElse(permissions.targetScope(caller, institutionId, null),
                institutionId == null ? RbacScope.tenant() : RbacScope.institution(institutionId));
    }

    /** May the caller do this on a record of this institution? A null institution means the whole university. */
    boolean can(UUID tenantId, TenantPrincipal actor, String action, UUID institutionId) {
        RbacPrincipal caller = new RbacPrincipal(tenantId, actor.userAccountId());
        return permissions.can(caller, action, writeScope(caller, institutionId), RbacTarget.NONE).allowed();
    }

    void authorize(UUID tenantId, TenantPrincipal actor, String action, UUID institutionId) {
        RbacPrincipal caller = new RbacPrincipal(tenantId, actor.userAccountId());
        permissions.authorize(caller, action, writeScope(caller, institutionId), RbacTarget.NONE);
    }

    /**
     * Permission to read the exam setup with any one of these actions. Returns the institution to read: the one asked
     * for, else the caller's own; null for a tenant-wide caller who asked for none.
     */
    UUID authorizeRead(UUID tenantId, TenantPrincipal actor, UUID institutionId, String... actions) {
        RbacPrincipal caller = new RbacPrincipal(tenantId, actor.userAccountId());
        RbacScope own = Objects.requireNonNullElse(permissions.ownScope(caller), RbacScope.tenant());
        UUID wanted = institutionId != null ? institutionId : own.institutionId();
        RbacScope scope = Objects.equals(wanted, own.institutionId()) ? own : writeScope(caller, wanted);
        for (String action : actions) {
            if (permissions.can(caller, action, scope, RbacTarget.NONE).allowed()) return wanted;
        }
        throw new UnauthorizedException("You do not have permission to see the exam rules and patterns of this institution.");
    }

    String tenantType(UUID tenantId) {
        return jdbc.query("SELECT tenant_type FROM app.tenant_local WHERE tenant_id=?",
                rs -> rs.next() ? rs.getString(1) : null, tenantId);
    }

    boolean isUniversity(UUID tenantId) { return UNIVERSITY.equals(tenantType(tenantId)); }

    /** Two changes of the same kind in one tenant wait for each other until the first one is saved. */
    void lock(UUID tenantId, String what) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, what + ":" + tenantId);
    }

    /** At most two decimals, as the marks columns keep. */
    static BigDecimal number(BigDecimal value, BigDecimal least, BigDecimal most, String message, String field) {
        if (value == null || value.compareTo(least) < 0 || value.compareTo(most) > 0 || value.stripTrailingZeros().scale() > 2) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", message, field);
        }
        return value;
    }

    static String name(String value, int least, int most, String message, String field) {
        String name = value == null ? "" : value.trim();
        if (name.length() < least || name.length() > most) throw new BusinessRuleViolationException("VALIDATION_FAILED", message, field);
        return name;
    }

    /**
     * D1 C5: in a standalone school or college the Principal is told of every change. A university has the Registrar's
     * own process, so nobody is told there. Best effort: a failed notice never undoes the change.
     */
    void tellPrincipals(UUID tenantId, UUID institutionId, TenantPrincipal actor, String entityType, UUID entityId,
            int version, String title, String body) {
        if (notifier == null || isUniversity(tenantId)) return;
        try {
            List<UUID> principals = jdbc.query("""
                    SELECT DISTINCT ura.user_account_id
                      FROM app.user_role_assignment ura
                      JOIN app.role_definition rd ON rd.tenant_id=ura.tenant_id AND rd.role_definition_id=ura.role_definition_id
                     WHERE ura.tenant_id=? AND COALESCE(rd.base_standard_role, rd.role_code) IN ('SCHOOL_PRINCIPAL','PRINCIPAL_COLLEGE')
                       AND ura.status='ACTIVE' AND rd.status='ACTIVE' AND (ura.effective_to IS NULL OR ura.effective_to>now())
                       AND (?::uuid IS NULL OR ura.scope_type='TENANT' OR ura.institution_id=?::uuid)
                    """, (rs, i) -> rs.getObject(1, UUID.class), tenantId, institutionId, institutionId);
            for (UUID principal : principals) {
                if (principal.equals(actor.userAccountId())) continue;
                // The notice table only takes seeded trigger codes; this is the seeded code for exam grading changes (C5).
                notifier.notify(tenantId, principal, institutionId, GradeBandStore.SCHEME_CHANGED_TRIGGER, title, body,
                        entityType, entityId, actor.userAccountId(), "NORMAL",
                        entityType + "-" + entityId + "-" + version + "-" + principal);
            }
        } catch (RuntimeException ex) {
            log.warn("Could not tell the Principal about an exam setup change [tenant={}, {}={}]", tenantId, entityType, entityId, ex);
        }
    }
}
