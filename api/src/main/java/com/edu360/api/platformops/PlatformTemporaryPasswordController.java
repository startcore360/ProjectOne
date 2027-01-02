package com.edu360.api.platformops;

import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.PlatformPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.platformops.role.PlatformAuditWriter;

/** TPA-16 on the platform side: is a temporary password still waiting, and show it (audit logged). */
@RestController
@RequestMapping({"/v1/platform", "/api/platform"})
public class PlatformTemporaryPasswordController {

    private final PlatformPermissionService permissions;
    private final PlatformTemporaryPasswordVault vault;
    private final PlatformAuditWriter audit;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.edu360.api.identity.UserAccountRepository userAccounts;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.edu360.api.rbac.UserRoleAssignmentRepository assignments;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.edu360.api.rbac.RoleDefinitionRepository roles;

    public PlatformTemporaryPasswordController(PlatformPermissionService permissions,
                                               PlatformTemporaryPasswordVault vault, PlatformAuditWriter audit) {
        this.permissions = permissions;
        this.vault = vault;
        this.audit = audit;
    }

    @GetMapping("/platform-users/{id}/temporary-password")
    public ResponseEntity<Map<String, Boolean>> userPending(@PathVariable UUID id, Authentication authentication) {
        permissions.authorize(principal(authentication), "PLATFORM_USER_MANAGE");
        return noStore(Map.of("pending", vault.enabled() && vault.reveal(PlatformTemporaryPasswordVault.PLATFORM_USER, id).isPresent()));
    }

    @PostMapping("/platform-users/{id}/temporary-password")
    public ResponseEntity<Map<String, String>> userReveal(@PathVariable UUID id, Authentication authentication) {
        PlatformPrincipal principal = principal(authentication);
        permissions.authorize(principal, "PLATFORM_USER_MANAGE");
        String value = vault.reveal(PlatformTemporaryPasswordVault.PLATFORM_USER, id).orElseThrow(PlatformTemporaryPasswordController::none);
        audit.record(principal, null, "PLATFORM_USER_TEMP_PASSWORD_VIEWED", "READ", "PLATFORM_USER_MANAGE", "PLATFORM_USER", id, PlatformAuditWriter.SUCCESS);
        return noStore(Map.of("temporaryPassword", value));
    }

    /** Who runs this institution: read from its own user record (the list only has this at creation time). */
    @GetMapping("/tenants/{tenantId}/first-admin")
    public ResponseEntity<Map<String, Object>> firstAdmin(@PathVariable UUID tenantId, Authentication authentication) {
        permissions.authorize(principal(authentication), "TENANT_SETTINGS");
        com.edu360.api.tenant.TenantContext.set(tenantId, com.edu360.api.tenant.IsolationMode.SHARED, null, "ALL", java.util.Set.of(), null, null);
        try {
            var account = userAccounts == null ? java.util.Optional.<com.edu360.api.identity.UserAccount>empty()
                    : userAccounts.findByIdTenantIdAndStatus(tenantId, com.edu360.api.identity.UserAccountStatus.ACTIVE).stream()
                            .min(java.util.Comparator.comparingInt((com.edu360.api.identity.UserAccount a) -> isOwnerAdmin(tenantId, a) ? 0 : 1)
                                    .thenComparing(a -> String.valueOf(a.getCreatedAt())));
            return noStore(account.<Map<String, Object>>map(a -> Map.of(
                    "name", a.getDisplayName() == null ? "" : a.getDisplayName(),
                    "email", a.getEmail() == null ? "" : a.getEmail(),
                    "mobile", a.getMobile() == null ? "" : a.getMobile(),
                    "status", String.valueOf(a.getStatus()))).orElse(Map.of()));
        } finally {
            com.edu360.api.tenant.TenantContext.clear();
        }
    }

    @GetMapping("/tenants/{tenantId}/admin-temporary-password")
    public ResponseEntity<Map<String, Boolean>> adminPending(@PathVariable UUID tenantId, Authentication authentication) {
        permissions.authorize(principal(authentication), "TENANT_SETTINGS");
        return noStore(Map.of("pending", vault.enabled() && vault.reveal(PlatformTemporaryPasswordVault.TENANT_ADMIN, tenantId).isPresent()));
    }

    @PostMapping("/tenants/{tenantId}/admin-temporary-password")
    public ResponseEntity<Map<String, String>> adminReveal(@PathVariable UUID tenantId, Authentication authentication) {
        PlatformPrincipal principal = principal(authentication);
        permissions.authorize(principal, "TENANT_SETTINGS");
        String value = vault.reveal(PlatformTemporaryPasswordVault.TENANT_ADMIN, tenantId).orElseThrow(PlatformTemporaryPasswordController::none);
        audit.record(principal, tenantId, "FIRST_ADMIN_TEMP_PASSWORD_VIEWED", "READ", "TENANT_SETTINGS", "TENANT", tenantId, PlatformAuditWriter.SUCCESS);
        return noStore(Map.of("temporaryPassword", value));
    }

    /** The first admin holds the School, College or University Admin role for the whole institution. */
    private boolean isOwnerAdmin(UUID tenantId, com.edu360.api.identity.UserAccount account) {
        if (assignments == null || roles == null) {
            return false;
        }
        return assignments.findByIdTenantIdAndUserAccountIdAndStatus(tenantId, account.getId().getUserAccountId(),
                        com.edu360.api.rbac.AssignmentStatus.ACTIVE).stream()
                .filter(a -> a.getScopeType() == com.edu360.api.rbac.ScopeType.TENANT)
                .anyMatch(a -> roles.findById(new com.edu360.api.rbac.RoleDefinitionId(tenantId, a.getRoleDefinitionId()))
                        .map(role -> java.util.Set.of("SCHOOL_ADMIN", "COLLEGE_ADMIN", "UNIVERSITY_ADMIN").contains(role.getRoleCode()))
                        .orElse(false));
    }

    private static ResourceNotFoundException none() {
        return new ResourceNotFoundException("There is no temporary password to show. The person may have set their own, or it expired. Reset the password to make a new one.");
    }

    private static PlatformPrincipal principal(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof PlatformPrincipal principal)) {
            throw new UnauthorizedException("Platform credentials required; no platform principal on this request.");
        }
        return principal;
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(body);
    }
}
