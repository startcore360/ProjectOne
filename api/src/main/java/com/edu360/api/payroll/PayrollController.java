package com.edu360.api.payroll;

import java.time.YearMonth;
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

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

@RestController
@RequestMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/payroll",
        "/api/tenants/{tenantId}/institutions/{institutionId}/payroll"})
public class PayrollController {
    private final PayrollOrchestrationService payroll;

    public PayrollController(PayrollOrchestrationService payroll) {
        this.payroll = payroll;
    }

    @PostMapping("/drafts")
    public ResponseEntity<PayrollOrchestrationService.PayrollRunPreview> createDraft(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @Valid @RequestBody DraftRequest request, Authentication authentication) {
        TenantPrincipal principal = principal(tenantId, authentication);
        return ResponseEntity.status(201).body(payroll.createDraft(
                tenantId, principal, institutionId, request.month()));
    }

    @GetMapping("/drafts/{month}")
    public ResponseEntity<PayrollOrchestrationService.PayrollRunPreview> preview(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @PathVariable String month, Authentication authentication) {
        TenantPrincipal principal = principal(tenantId, authentication);
        return ResponseEntity.ok(payroll.preview(tenantId, principal, institutionId, YearMonth.parse(month)));
    }

    private static TenantPrincipal principal(UUID tenantId, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException(
                    "Your institution session could not be verified. Sign in again or contact your Admin.");
        }
        return principal;
    }

    public record DraftRequest(@NotNull YearMonth month) {}
}
