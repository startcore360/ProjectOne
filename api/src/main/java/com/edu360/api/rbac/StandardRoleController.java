package com.edu360.api.rbac;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.dto.StandardRoleResponse;
import com.edu360.api.rbac.dto.UpdateRoleActionSetRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** A standalone school or college's own copy of the standard roles (TPA-03). */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}/standard-roles/{roleCode}", "/api/tenants/{tenantId}/standard-roles/{roleCode}"})
@RequiredArgsConstructor
@Tag(name = "Roles & Permissions")
public class StandardRoleController {

    private final StandardRoleEditService service;

    @GetMapping
    @Operation(summary = "What a standard role may do in this tenant (ROLE_CUSTOM_MANAGE)")
    public ResponseEntity<StandardRoleResponse> get(@PathVariable UUID tenantId, @PathVariable String roleCode,
            Authentication authentication) {
        return ResponseEntity.ok(service.get(principal(tenantId, authentication), roleCode));
    }

    @PostMapping("/action-set")
    @Operation(summary = "Change a standard role in a standalone tenant (TPA-03)")
    public ResponseEntity<StandardRoleResponse> update(@PathVariable UUID tenantId, @PathVariable String roleCode,
            @Valid @RequestBody UpdateRoleActionSetRequest request, Authentication authentication) {
        List<String> codes = request.actionCodes() == null ? List.of() : request.actionCodes();
        return ResponseEntity.ok(service.update(principal(tenantId, authentication), roleCode, codes));
    }

    @PostMapping("/reset")
    @Operation(summary = "Put a standard role back to its default permissions (TPA-03)")
    public ResponseEntity<StandardRoleResponse> reset(@PathVariable UUID tenantId, @PathVariable String roleCode,
            Authentication authentication) {
        return ResponseEntity.ok(service.reset(principal(tenantId, authentication), roleCode));
    }

    private RbacPrincipal principal(UUID tenantId, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)) {
            throw new UnauthorizedException("Tenant credentials required; no tenant principal on this request.");
        }
        if (!tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException("tenantId in path does not match authenticated tenant.");
        }
        return new RbacPrincipal(principal.tenantId(), principal.userAccountId());
    }
}
