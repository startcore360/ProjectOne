package com.edu360.api.finance;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class FeeSetupController {
    private final FeeSetupService service;

    @GetMapping({"/v1/tenants/{tenantId}/fee-setup/institutions", "/api/tenants/{tenantId}/fee-setup/institutions"})
    public List<Map<String, Object>> institutions(@PathVariable UUID tenantId, Authentication auth) {
        return service.institutions(tenantId, principal(auth, tenantId));
    }

    @GetMapping({"/v1/tenants/{tenantId}/fee-setup/options", "/api/tenants/{tenantId}/fee-setup/options"})
    public Map<String, Object> options(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            Authentication auth) {
        return service.options(tenantId, principal(auth, tenantId), institutionId);
    }

    @PostMapping({"/v1/tenants/{tenantId}/fee-heads", "/api/tenants/{tenantId}/fee-heads"})
    public Map<String, Object> createHead(@PathVariable UUID tenantId, @RequestBody FeeSetupService.FeeHeadRequest request,
            Authentication auth) {
        return service.createHead(tenantId, principal(auth, tenantId), request);
    }

    @PostMapping({"/v1/tenants/{tenantId}/fee-policies", "/api/tenants/{tenantId}/fee-policies"})
    public Map<String, Object> createPolicy(@PathVariable UUID tenantId,
            @RequestBody FeeSetupService.FeePolicyRequest request, Authentication auth) {
        return service.createPolicy(tenantId, principal(auth, tenantId), request);
    }

    @PostMapping({"/v1/tenants/{tenantId}/fee-policies/standard", "/api/tenants/{tenantId}/fee-policies/standard"})
    public Map<String, Object> createStandardPolicy(@PathVariable UUID tenantId,
            @RequestBody FeeSetupService.StandardPolicyRequest request, Authentication auth) {
        return service.createStandardPolicy(tenantId, principal(auth, tenantId), request);
    }

    @PutMapping({"/v1/tenants/{tenantId}/fee-policies/{id}", "/api/tenants/{tenantId}/fee-policies/{id}"})
    public Map<String, Object> updatePolicy(@PathVariable UUID tenantId, @PathVariable("id") UUID id,
            @RequestBody FeeSetupService.FeePolicyRequest request, Authentication auth) {
        return service.updatePolicy(tenantId, principal(auth, tenantId), id, request);
    }

    @GetMapping({"/v1/tenants/{tenantId}/fee-structures/{id}/assignment-preview",
                 "/api/tenants/{tenantId}/fee-structures/{id}/assignment-preview"})
    public Map<String, Object> previewAssignment(@PathVariable UUID tenantId, @PathVariable("id") UUID id,
            Authentication auth) {
        return service.previewAssignment(tenantId, principal(auth, tenantId), id);
    }

    @PostMapping({"/v1/tenants/{tenantId}/fee-structures/{id}/assign-all",
                  "/api/tenants/{tenantId}/fee-structures/{id}/assign-all"})
    public Map<String, Object> assignAll(@PathVariable UUID tenantId, @PathVariable("id") UUID id,
            Authentication auth) {
        return service.assignAll(tenantId, principal(auth, tenantId), id);
    }

    @GetMapping({"/v1/tenants/{tenantId}/fee-reports/daily", "/api/tenants/{tenantId}/fee-reports/daily"})
    public List<Map<String, Object>> dailyReport(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            Authentication auth) {
        return service.dailyReport(tenantId, principal(auth, tenantId), institutionId, from, to);
    }

    @GetMapping({"/v1/tenants/{tenantId}/fee-reports/daily.csv", "/api/tenants/{tenantId}/fee-reports/daily.csv"})
    public ResponseEntity<String> dailyCsv(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            Authentication auth) {
        String csv = service.dailyReportCsv(tenantId, principal(auth, tenantId), institutionId, from, to);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=fee-collection.csv")
                .contentType(MediaType.parseMediaType("text/csv")).body(csv);
    }

    @GetMapping({"/v1/tenants/{tenantId}/fee-reports/dues", "/api/tenants/{tenantId}/fee-reports/dues"})
    public List<Map<String, Object>> dues(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            Authentication auth) {
        return service.dues(tenantId, principal(auth, tenantId), institutionId);
    }

    private TenantPrincipal principal(Authentication authentication, UUID tenantId) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException("Authenticated tenant principal required.");
        }
        return principal;
    }
}
