package com.edu360.api.finance;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionDecision;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Who may open the fee records of one student: the student, the primary parent, or staff of the student's institution.
 */
final class FeeAccountAccess {
    private FeeAccountAccess() {}

    /** SQL: the student of alias sp is the caller, or the caller is the active primary parent. Needs :actorId. */
    static final String OWN_STUDENT = """
            (sp.user_account_id=:actorId
             OR EXISTS (SELECT 1 FROM app.student_guardian_link sgl
                          JOIN app.guardian_profile gp
                            ON gp.tenant_id=sgl.tenant_id AND gp.guardian_profile_id=sgl.guardian_profile_id
                         WHERE sgl.tenant_id=sp.tenant_id AND sgl.student_profile_id=sp.student_profile_id
                           AND sgl.status='ACTIVE' AND sgl.is_primary=true AND gp.user_account_id=:actorId))
            """;

    /** Families pass with one of familyActions, staff with one of staffActions in the student's institution. */
    static void authorize(NamedParameterJdbcTemplate jdbc, PermissionEvaluatorService permissions, TenantPrincipal actor,
            UUID tenantId, UUID institutionId, UUID studentProfileId, String[] familyActions, String[] staffActions) {
        Boolean own = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM app.student_profile sp"
                + " WHERE sp.tenant_id=:tenantId AND sp.student_profile_id=:studentProfileId AND " + OWN_STUDENT + ")",
                new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("studentProfileId", studentProfileId)
                        .addValue("actorId", actor.userAccountId()), Boolean.class);
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        if (Boolean.TRUE.equals(own)) {
            RbacScope ownScope = permissions.ownScope(principal);
            // A staff member may also be a parent of this student; then their staff right is enough.
            if (allows(permissions, principal, ownScope, familyActions) || !isStaff(actor)) {
                authorizeAny(permissions, principal, ownScope, familyActions);
                return;
            }
        }
        authorizeStaff(permissions, actor, tenantId, institutionId, staffActions);
    }

    /**
     * RECEIPT_DOWNLOAD is given to staff and also to students and parents ("Own institution / self / own children", D3).
     * A family login can hold it with the scope of the institution, so the action alone must never open the records of
     * other students to a student or parent.
     */
    static void authorizeStaff(PermissionEvaluatorService permissions, TenantPrincipal actor, UUID tenantId,
            UUID institutionId, String... actions) {
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        RbacScope scope = institutionId == null ? RbacScope.tenant() : RbacScope.institution(institutionId);
        if (isStaff(actor)) authorizeAny(permissions, principal, scope, actions);
        else permissions.authorize(principal, "LEDGER_VIEW", scope, RbacTarget.NONE);
    }

    /** Passes when one of the actions is allowed. When none is, the refusal of the first one is thrown. */
    static void authorizeAny(PermissionEvaluatorService permissions, RbacPrincipal principal, RbacScope scope, String... actions) {
        if (!allows(permissions, principal, scope, actions)) {
            permissions.authorize(principal, actions[0], scope, RbacTarget.NONE);
        }
    }

    private static boolean allows(PermissionEvaluatorService permissions, RbacPrincipal principal, RbacScope scope, String... actions) {
        for (String action : actions) {
            PermissionDecision decision = permissions.can(principal, action, scope, RbacTarget.NONE);
            if (decision != null && decision.allowed()) return true;
        }
        return false;
    }

    private static boolean isStaff(TenantPrincipal actor) {
        return actor.userType() == UserType.STAFF || actor.userType() == UserType.GOVERNANCE;
    }
}
