package com.edu360.api.rbac;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.auth.TemporaryPasswordVault;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.dto.InstitutionScopeRequest;

import jakarta.validation.Valid;

/** TPA-16: tells whether an account still has a temporary password, and shows it (audit logged). */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}/users/{userId}/temporary-password", "/api/tenants/{tenantId}/users/{userId}/temporary-password"})
public class TemporaryPasswordController {

    private final PermissionEvaluatorService permissionEvaluatorService;
    private final UserGovernanceGuard userGovernanceGuard;
    private final TemporaryPasswordVault vault;
    private final AuditLogService auditLogService;

    public TemporaryPasswordController(PermissionEvaluatorService permissionEvaluatorService,
                                       UserGovernanceGuard userGovernanceGuard, TemporaryPasswordVault vault,
                                       AuditLogService auditLogService) {
        this.permissionEvaluatorService = permissionEvaluatorService;
        this.userGovernanceGuard = userGovernanceGuard;
        this.vault = vault;
        this.auditLogService = auditLogService;
    }

    /** Is there one? Any person who may reset this password may ask. */
    @GetMapping
    public ResponseEntity<Map<String, Boolean>> status(@PathVariable UUID tenantId, @PathVariable UUID userId,
                                                       Authentication authentication) {
        UserRequestSupport.requireTenantPrincipal(authentication, tenantId);
        return noStore(Map.of("pending", vault.enabled() && vault.exists(tenantId, userId)));
    }

    /** Shows it. Needs the same permission as a password reset, at the stated institution. */
    @PostMapping
    public ResponseEntity<Map<String, String>> reveal(@PathVariable UUID tenantId, @PathVariable UUID userId,
                                                      @Valid @RequestBody InstitutionScopeRequest request,
                                                      Authentication authentication) {
        TenantPrincipal principal = UserRequestSupport.requireTenantPrincipal(authentication, tenantId);
        permissionEvaluatorService.authorize(new RbacPrincipal(principal.tenantId(), principal.userAccountId()),
                "USER_PASSWORD_RESET_UNLOCK", RbacScope.institution(request.institutionId()), RbacTarget.of(userId));
        if (userGovernanceGuard != null) {
            userGovernanceGuard.checkTargetUserAuthority(tenantId, principal.userAccountId(), userId, request.institutionId());
        }
        Optional<String> password = vault.reveal(tenantId, userId);
        String value = password.orElseThrow(() -> new ResourceNotFoundException(
                "There is no temporary password to show. The person may have set their own, or it expired. Reset the password to make a new one."));
        auditLogService.record(AuditEventType.USER_PASSWORD_RESET, null, userId.toString(), "0.0.0.0",
                "Temporary password of user " + userId + " was viewed by admin " + principal.userAccountId());
        return noStore(Map.of("temporaryPassword", value));
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(body);
    }
}
