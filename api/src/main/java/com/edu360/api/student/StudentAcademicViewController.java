package com.edu360.api.student;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class StudentAcademicViewController {
    private final StudentAcademicViewService service;

    @GetMapping({"/v1/tenants/{tenantId}/students/{studentId}/attendance", "/api/tenants/{tenantId}/students/{studentId}/attendance"})
    public Map<String, Object> attendance(@PathVariable UUID tenantId, @PathVariable UUID studentId, Authentication auth) {
        return service.attendance(tenantId, principal(auth, tenantId), studentId);
    }

    @GetMapping({"/v1/tenants/{tenantId}/students/{studentId}/results", "/api/tenants/{tenantId}/students/{studentId}/results"})
    public Map<String, Object> results(@PathVariable UUID tenantId, @PathVariable UUID studentId, Authentication auth) {
        return service.results(tenantId, principal(auth, tenantId), studentId);
    }

    private static TenantPrincipal principal(Authentication auth, UUID tenantId) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p) || !p.tenantId().equals(tenantId)) {
            throw new UnauthorizedException("Tenant authentication is required.");
        }
        return p;
    }
}
