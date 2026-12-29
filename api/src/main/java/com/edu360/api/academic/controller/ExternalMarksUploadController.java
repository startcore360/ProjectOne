package com.edu360.api.academic.controller;

import com.edu360.api.academic.ExternalMarksUploadService;
import com.edu360.api.academic.ExternalMarksUploadService.UploadRequest;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.security.ApiRateLimitFilter;
import com.edu360.api.security.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Outside marks from a CSV file (D5 createExternalMarksUpload). A check answers 200; a save answers 202, waiting for approval. */
@RestController
@RequestMapping({"/api/tenants/{tenantId}/external-marks-uploads", "/v1/tenants/{tenantId}/external-marks-uploads"})
public class ExternalMarksUploadController {
    private final ExternalMarksUploadService service;
    private RateLimitService rateLimits;

    public ExternalMarksUploadController(ExternalMarksUploadService service) { this.service = service; }

    @Autowired(required = false)
    public void setRateLimits(RateLimitService rateLimits) { this.rateLimits = rateLimits; }

    @GetMapping("/template")
    public Map<String, Object> template(@PathVariable UUID tenantId, @RequestParam UUID examScheduleId,
            @RequestParam UUID sectionId, Authentication auth) {
        return service.template(tenantId, principal(auth, tenantId), examScheduleId, sectionId);
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> upload(@PathVariable UUID tenantId, @Valid @RequestBody UploadRequest body,
            Authentication auth, HttpServletRequest request) {
        TenantPrincipal actor = principal(auth, tenantId);
        if (rateLimits != null) rateLimits.checkBulkImport(tenantId, actor.userAccountId(), ApiRateLimitFilter.clientIp(request));
        return ResponseEntity.status(body.checkOnly() ? HttpStatus.OK : HttpStatus.ACCEPTED).body(service.upload(tenantId, actor, body));
    }

    private static TenantPrincipal principal(Authentication auth, UUID tenantId) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) {
            throw new UnauthorizedException("Tenant authentication is required.");
        }
        if (!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Exam paper not found.");
        return p;
    }
}
