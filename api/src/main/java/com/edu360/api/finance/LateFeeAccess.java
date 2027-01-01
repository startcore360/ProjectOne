package com.edu360.api.finance;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/** Who may see late fee rules, fines and waivers: the people who set, ask, approve or read the fee ledger. */
@Component
@RequiredArgsConstructor
class LateFeeAccess {
    private static final List<String> READ = List.of("LATE_FEE_RULES_SET", "LATE_FEE_WAIVER_REQUEST",
            "LATE_FEE_WAIVER_APPROVE", "LEDGER_VIEW");

    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;

    static TenantPrincipal principal(Authentication authentication, UUID tenantId) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException("Authenticated tenant principal required.");
        }
        return principal;
    }

    void requireRead(UUID tenantId, TenantPrincipal actor, UUID institutionId) {
        RbacPrincipal principal = new RbacPrincipal(tenantId, actor.userAccountId());
        RbacScope scope = RbacScope.institution(institutionId);
        if (READ.stream().noneMatch(action -> permissions.can(principal, action, scope, RbacTarget.NONE).allowed())) {
            throw new UnauthorizedException("You do not have permission to see late fees here.");
        }
    }

    void require(UUID tenantId, TenantPrincipal actor, String action, UUID institutionId) {
        permissions.authorize(new RbacPrincipal(tenantId, actor.userAccountId()), action,
                RbacScope.institution(institutionId), RbacTarget.NONE);
    }

    void requireInstitution(UUID tenantId, UUID institutionId) {
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM app.institution WHERE tenant_id=:t AND institution_id=:i)",
                new MapSqlParameterSource("t", tenantId).addValue("i", institutionId), Boolean.class);
        if (!Boolean.TRUE.equals(exists)) throw new ResourceNotFoundException("Institution not found.");
    }
}
