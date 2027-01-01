package com.edu360.api.finance;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ConcessionController {
    private final ConcessionService service;

    @PostMapping({"/v1/tenants/{tenantId}/concessions", "/api/tenants/{tenantId}/concessions"})
    public Map<String, Object> request(@PathVariable UUID tenantId,
            @RequestBody ConcessionService.ConcessionRequest request, Authentication authentication) {
        return service.request(tenantId, principal(authentication, tenantId), request);
    }

    @GetMapping({"/v1/tenants/{tenantId}/concessions", "/api/tenants/{tenantId}/concessions"})
    public List<Map<String, Object>> list(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            @RequestParam(required = false) String status, @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID studentFeeAccountId, Authentication authentication) {
        return service.list(tenantId, principal(authentication, tenantId), institutionId, status, q, studentFeeAccountId);
    }

    @GetMapping({"/v1/tenants/{tenantId}/student-installments/{installmentId}/concession-options",
                 "/api/tenants/{tenantId}/student-installments/{installmentId}/concession-options"})
    public Map<String, Object> options(@PathVariable UUID tenantId, @PathVariable UUID installmentId,
            Authentication authentication) {
        return service.options(tenantId, principal(authentication, tenantId), installmentId);
    }

    private static TenantPrincipal principal(Authentication authentication, UUID tenantId) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException("Authenticated tenant principal required.");
        }
        return principal;
    }
}
