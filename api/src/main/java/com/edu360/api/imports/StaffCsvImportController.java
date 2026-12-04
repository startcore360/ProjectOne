package com.edu360.api.imports;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.imports.dto.ImportJobResponse;
import com.edu360.api.imports.dto.ImportRowErrorResponse;
import com.edu360.api.imports.dto.ImportTemplateResponse;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.security.RateLimitService;

/** STAFF CSV endpoints sharing C1 import job and sign-in-sheet resources. */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}","/api/tenants/{tenantId}"})
public class StaffCsvImportController {
    private final StaffCsvImportService service;
    @Autowired(required = false) private RateLimitService rateLimits;
    public StaffCsvImportController(StaffCsvImportService service) { this.service=service; }

    @GetMapping("/staff-import-template")
    public ImportTemplateResponse template(@PathVariable UUID tenantId,@RequestParam UUID institutionId,
            Authentication authentication) {
        return service.template(principal(tenantId,authentication),institutionId);
    }
    @PostMapping("/staff-imports/check")
    public ResponseEntity<ImportJobResponse> check(@PathVariable UUID tenantId,@RequestParam UUID institutionId,
            @RequestBody CsvBody body,Authentication authentication) {
        RbacPrincipal actor = principal(tenantId,authentication);
        if(rateLimits!=null) rateLimits.checkBulkImport(tenantId,actor.userAccountId(),remoteAddress());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(service.check(actor,institutionId,body.csvContent()));
    }
    @PostMapping("/staff-imports/{jobId}/start")
    public ImportJobResponse start(@PathVariable UUID tenantId,@PathVariable UUID jobId,@RequestBody StartBody body,
            Authentication authentication) {
        return service.start(principal(tenantId,authentication),jobId,body.importMode());
    }
    @GetMapping("/staff-imports/{jobId}/errors")
    public List<ImportRowErrorResponse> errors(@PathVariable UUID tenantId,@PathVariable UUID jobId,Authentication authentication) {
        return service.errors(principal(tenantId,authentication),jobId);
    }
    private static String remoteAddress() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest().getRemoteAddr();
        }
        return "UNKNOWN";
    }

    private RbacPrincipal principal(UUID tenantId,Authentication authentication) {
        if(authentication==null||!(authentication.getPrincipal() instanceof TenantPrincipal p)||!tenantId.equals(p.tenantId()))
            throw new UnauthorizedException("Sign in with the correct institution account to manage staff imports. Contact your Admin if access should be available.");
        return new RbacPrincipal(p.tenantId(),p.userAccountId());
    }
    public record CsvBody(String csvContent) {}
    public record StartBody(String importMode) {}
}
