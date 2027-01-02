package com.edu360.api.platformops;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ApiException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.files.FileStorage;
import com.edu360.api.files.SafeUpload;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;

/**
 * TPA-28: the School Admin or College Admin sets the logo of their own school or college.
 *
 * WHO: the active role must be one of the two Admins AND hold ID_CARD_TEMPLATE_MANAGE (the right that already covers
 * what the institution's cards look like). The Principal holds that right too, but does not set the logo.
 * The logo belongs to the whole tenant, so in a group of institutions the Admin of one institution may not change it.
 * HOW: PNG only, because an SVG cannot be printed on an ID card. The row is written through
 * platform.fn_set_own_tenant_logo (sql/167): this app has no write access to platform.tenant.
 */
@Service
public class TenantLogoService {

    static final Set<String> ROLES = Set.of("SCHOOL_ADMIN", "COLLEGE_ADMIN");
    private static final String ACTION = "ID_CARD_TEMPLATE_MANAGE";

    private final PermissionEvaluatorService permissions;
    private final TenantRepository tenants;
    private final FileStorage storage;
    private final SafeUpload safeUpload;
    private final JdbcTemplate jdbc;
    private final AuditLogService audit;

    public TenantLogoService(PermissionEvaluatorService permissions, TenantRepository tenants, FileStorage storage,
            SafeUpload safeUpload, JdbcTemplate jdbc, AuditLogService audit) {
        this.permissions = permissions;
        this.tenants = tenants;
        this.storage = storage;
        this.safeUpload = safeUpload;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional
    public void save(TenantPrincipal principal, byte[] bytes) {
        authorize(principal);
        if (bytes == null || bytes.length == 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "LOGO_REQUIRED", "Choose a logo file first.");
        }
        if (!TenantBrandingService.PNG.equals(TenantBrandingService.checkLogo(bytes))) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "LOGO_TYPE",
                    "Use a PNG picture. An SVG logo cannot be printed on ID cards.");
        }
        safeUpload.requireClean(bytes);
        UUID fileId = UUID.randomUUID();
        write(principal, fileId, storage.store(principal.tenantId(), fileId, new ByteArrayInputStream(bytes)),
                TenantBrandingService.PNG);
    }

    @Transactional
    public void remove(TenantPrincipal principal) {
        authorize(principal);
        write(principal, null, null, null);
    }

    private void authorize(TenantPrincipal principal) {
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        RbacScope scope = permissions.ownScope(caller);
        permissions.authorize(caller, ACTION, scope, RbacTarget.NONE);
        if (!ROLES.contains(String.valueOf(TenantContext.currentActiveRoleCode()))) {
            throw new UnauthorizedException("Only the School Admin or College Admin can change the logo.");
        }
        if (scope.scopeType() != ScopeType.TENANT) {
            String type = tenants.findById(principal.tenantId()).map(Tenant::getTenantType).orElse("");
            if (!Set.of("STANDALONE_SCHOOL", "STANDALONE_COLLEGE").contains(type)) {
                throw new UnauthorizedException("This logo is shared by all institutions of your group, so one institution cannot change it.");
            }
        }
    }

    private void write(TenantPrincipal principal, UUID fileId, String key, String contentType) {
        UUID old = jdbc.queryForObject("SELECT platform.fn_set_own_tenant_logo(?::uuid,?::uuid,?,?)", UUID.class,
                principal.tenantId(), fileId, key, contentType);
        audit.record(new AuditEntry(AuditEventType.EDIT, ACTION, "TENANT_LOGO", principal.tenantId(), null,
                logo(old), logo(fileId), 1, "P", "SUCCESS"));
    }

    private static Map<String, Object> logo(UUID fileId) {
        Map<String, Object> value = new HashMap<>();
        value.put("logo", fileId == null ? "NONE" : fileId.toString());
        return value;
    }
}
