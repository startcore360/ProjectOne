package com.edu360.api.selfservice;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The staff leave rule of one institution: count the off days between two leave days (UD-53, LEAVE_TYPES_SET). */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/staff-leave-rule",
                 "/api/tenants/{tenantId}/institutions/{institutionId}/staff-leave-rule"})
public class StaffLeaveRuleController {
    public record StaffLeaveRule(Boolean countDaysBetween) {}

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final AuditLogService audit;

    public StaffLeaveRuleController(JdbcTemplate jdbc, PermissionEvaluatorService permissions, AuditLogService audit) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public StaffLeaveRule get(@PathVariable UUID tenantId, @PathVariable UUID institutionId, Authentication authentication) {
        authorize(tenantId, institutionId, authentication);
        return new StaffLeaveRule(current(tenantId, institutionId));
    }

    @PutMapping
    @Transactional
    public StaffLeaveRule save(@PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @RequestBody StaffLeaveRule body, Authentication authentication) {
        UUID actor = authorize(tenantId, institutionId, authentication);
        if (body == null || body.countDaysBetween() == null) {
            throw new BusinessRuleViolationException("VALIDATION_FAILED", "Choose on or off for this rule.", "countDaysBetween");
        }
        boolean before = current(tenantId, institutionId);
        jdbc.update("""
                INSERT INTO app.staff_leave_rule (tenant_id,institution_id,count_days_between,created_by,updated_by)
                VALUES (?,?,?,?,?)
                ON CONFLICT (tenant_id,institution_id)
                DO UPDATE SET count_days_between=EXCLUDED.count_days_between,updated_by=EXCLUDED.updated_by
                """, tenantId, institutionId, body.countDaysBetween(), actor, actor);
        if (before != body.countDaysBetween()) {
            audit.record(new AuditEntry(AuditEventType.TENANT_SETTINGS_UPDATED, "LEAVE_TYPES_SET", "INSTITUTION",
                    institutionId, institutionId, Map.of("count_days_between", before),
                    Map.of("count_days_between", body.countDaysBetween()), 1, "N", "SUCCESS"));
        }
        return body;
    }

    private boolean current(UUID tenantId, UUID institutionId) {
        List<Boolean> rows = jdbc.query(
                "SELECT count_days_between FROM app.staff_leave_rule WHERE tenant_id=? AND institution_id=?",
                (rs, n) -> rs.getBoolean(1), tenantId, institutionId);
        return !rows.isEmpty() && Boolean.TRUE.equals(rows.get(0));
    }

    private UUID authorize(UUID tenantId, UUID institutionId, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException("Your sign-in could not be checked. Sign in again.");
        }
        permissions.authorize(new RbacPrincipal(tenantId, principal.userAccountId()), "LEAVE_TYPES_SET",
                RbacScope.institution(institutionId), RbacTarget.NONE);
        return principal.userAccountId();
    }
}
