package com.edu360.api.institution;

import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.RbacPrincipal;

/** Read-only People readiness endpoint. */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}/people-readiness","/api/tenants/{tenantId}/people-readiness"})
public class StaffPeopleReadinessController {
    private final StaffPeopleReadinessService service;
    public StaffPeopleReadinessController(StaffPeopleReadinessService service) { this.service=service; }

    @GetMapping
    public StaffPeopleReadinessService.Readiness get(@PathVariable UUID tenantId,
            @RequestParam UUID institutionId, Authentication authentication) {
        if(authentication==null || !(authentication.getPrincipal() instanceof TenantPrincipal principal))
            throw new UnauthorizedException("Sign in with an institution account to view People readiness. If access should be available, contact your Admin.");
        if(!tenantId.equals(principal.tenantId()))
            throw new ResourceNotFoundException("Institution not found.");
        return service.get(new RbacPrincipal(principal.tenantId(),principal.userAccountId()),institutionId);
    }
}
