package com.edu360.api.rbac;

import java.time.Instant;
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

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;

/** Hand work over, share it again (take back), and step in (TPA-02). Owner posts only. */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}/handovers", "/api/tenants/{tenantId}/handovers"})
@RequiredArgsConstructor
@Tag(name = "Handover and step-in", description = "Owner hands work to a role, steps in with a reason, takes it back (TPA-02)")
public class TenantHandoverController {

    public record ModeRequest(@NotBlank String roleDefinitionId, @NotBlank String mode) {}

    public record StepInRequest(String group, String actionCode, @NotBlank String reason) {}

    public record StepInResponse(Instant expiresAt) {}

    private final TenantHandoverService handovers;

    @GetMapping
    @Operation(summary = "Areas of work the owner can hand over, who holds them, and any open step-in")
    public ResponseEntity<List<TenantHandoverService.GroupState>> list(
            @PathVariable UUID tenantId, Authentication authentication) {
        return ResponseEntity.ok(handovers.list(caller(tenantId, authentication)));
    }

    @PostMapping("/{group}")
    @Operation(summary = "Hand a group of work to a role (HANDED_OVER) or share it again to take it back (SHARED)")
    public ResponseEntity<TenantHandoverService.GroupState> setMode(
            @PathVariable UUID tenantId, @PathVariable String group,
            @Valid @RequestBody ModeRequest request, Authentication authentication) {
        UUID roleId;
        try {
            roleId = UUID.fromString(request.roleDefinitionId());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Choose a role from the list.");
        }
        return ResponseEntity.ok(handovers.setMode(caller(tenantId, authentication), group, roleId, request.mode()));
    }

    @GetMapping("/step-ins")
    @Operation(summary = "The latest 50 step-ins of this institution (owner only)")
    public ResponseEntity<List<TenantHandoverService.StepInEntry>> stepInHistory(
            @PathVariable UUID tenantId, Authentication authentication) {
        return ResponseEntity.ok(handovers.history(caller(tenantId, authentication)));
    }

    @PostMapping("/step-ins")
    @Operation(summary = "Step in on handed-over work with a recorded reason (under 30 minutes)")
    public ResponseEntity<StepInResponse> stepIn(
            @PathVariable UUID tenantId, @Valid @RequestBody StepInRequest request, Authentication authentication) {
        Instant until = handovers.stepIn(caller(tenantId, authentication), request.group(), request.actionCode(), request.reason());
        return ResponseEntity.ok(new StepInResponse(until));
    }

    private RbacPrincipal caller(UUID tenantId, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)) {
            throw new UnauthorizedException("Please sign in again to continue.");
        }
        if (!tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException("This request does not belong to your institution.");
        }
        return new RbacPrincipal(principal.tenantId(), principal.userAccountId());
    }
}
