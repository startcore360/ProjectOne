package com.edu360.api.identity;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping({"/v1/tenants/{tenantId}", "/api/tenants/{tenantId}"})
public class StudentDetailsController {
    private final StudentDetailsService service;

    @GetMapping("/institutions/{institutionId}/students")
    public ResponseEntity<List<StudentDirectoryResponse>> directory(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, Authentication authentication) {
        return ResponseEntity.ok(service.directory(tenantId, institutionId, principal(authentication, tenantId)));
    }

    @GetMapping("/students/by-user/{userAccountId}")
    public ResponseEntity<StudentDirectoryResponse> byUserAccount(@PathVariable UUID tenantId,
            @PathVariable UUID userAccountId, Authentication authentication) {
        return ResponseEntity.ok(service.byUserAccount(tenantId, userAccountId, principal(authentication, tenantId)));
    }

    @GetMapping("/students/{studentId}/sensitive-details")
    public ResponseEntity<StudentSensitiveDetailsResponse> sensitiveDetails(@PathVariable UUID tenantId,
            @PathVariable UUID studentId, Authentication authentication) {
        return ResponseEntity.ok(service.sensitiveDetails(tenantId, studentId, principal(authentication, tenantId)));
    }

    private TenantPrincipal principal(Authentication authentication, UUID tenantId) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal p)
                || !tenantId.equals(p.tenantId())) {
            throw new AccessDeniedException("Sign in to the correct institution to view student records. If access is still denied, contact your Tenant Admin.");
        }
        return p;
    }
}
