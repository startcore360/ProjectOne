package com.edu360.api.academic.controller;

import com.edu360.api.academic.service.AttendanceBulkUploadService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.edu360.api.security.RateLimitService;

@RestController
@RequestMapping({"/api/tenants/{tenantId}/academic/attendance/uploads",
        "/v1/tenants/{tenantId}/academic/attendance/uploads"})
public class AttendanceBulkUploadController {
    private final AttendanceBulkUploadService service;
    @Autowired(required = false)
    private RateLimitService rateLimits;

    public AttendanceBulkUploadController(AttendanceBulkUploadService service) {
        this.service = service;
    }

    @GetMapping("/template")
    public Map<String,Object> template(@PathVariable UUID tenantId, @RequestParam UUID institutionId, Authentication auth) {
        return service.template(tenantId, principal(auth, tenantId), institutionId);
    }

    @PostMapping("/validate")
    public ResponseEntity<Map<String,Object>> validate(@PathVariable UUID tenantId,
            @Valid @RequestBody UploadRequest body, Authentication auth) {
        TenantPrincipal actor = principal(auth, tenantId);
        if (rateLimits != null) rateLimits.checkBulkImport(tenantId, actor.userAccountId(), remoteAddress());
        return ResponseEntity.status(HttpStatus.CREATED).body(service.validate(tenantId,
                actor, body.institutionId(), body.csvContent()));
    }

    @PostMapping("/{uploadId}/apply")
    public Map<String,Object> apply(@PathVariable UUID tenantId, @PathVariable UUID uploadId, Authentication auth) {
        return service.apply(tenantId, principal(auth, tenantId), uploadId);
    }

    private static String remoteAddress() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return com.edu360.api.security.ApiRateLimitFilter.clientIp(attributes.getRequest());
        }
        return "UNKNOWN";
    }

    private static TenantPrincipal principal(Authentication auth, UUID tenantId) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) {
            throw new UnauthorizedException("Sign in with your institution account to upload attendance.");
        }
        if (!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Attendance upload not found.");
        return p;
    }

    public record UploadRequest(@NotNull UUID institutionId, @NotBlank String csvContent) {}
}
