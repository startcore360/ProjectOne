package com.edu360.api.institution;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.RbacPrincipal;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/tenants/{tenantId}")
public class StaffOnboardingChecklistController {
    private final StaffOnboardingChecklistService service;
    public StaffOnboardingChecklistController(StaffOnboardingChecklistService service) { this.service=service; }

    @GetMapping("/institutions/{institutionId}/staff-onboarding-checklist/templates")
    public ResponseEntity<List<StaffOnboardingChecklistService.TemplateItem>> templates(
            @PathVariable UUID tenantId,@PathVariable UUID institutionId,Authentication auth) {
        return ResponseEntity.ok(service.templates(principal(auth,tenantId),institutionId));
    }

    @PutMapping("/institutions/{institutionId}/staff-onboarding-checklist/templates")
    public ResponseEntity<List<StaffOnboardingChecklistService.TemplateItem>> replaceTemplates(
            @PathVariable UUID tenantId,@PathVariable UUID institutionId,
            @RequestBody List<StaffOnboardingChecklistService.TemplateItem> items,Authentication auth) {
        return ResponseEntity.ok(service.replaceTemplates(principal(auth,tenantId),institutionId,items));
    }

    @GetMapping("/institutions/{institutionId}/staff/{staffId}/onboarding-checklist")
    public ResponseEntity<List<StaffOnboardingChecklistService.ChecklistItem>> checklist(
            @PathVariable UUID tenantId,@PathVariable UUID institutionId,@PathVariable UUID staffId,Authentication auth) {
        return ResponseEntity.ok(service.checklist(principal(auth,tenantId),institutionId,staffId));
    }

    @PatchMapping("/institutions/{institutionId}/staff/{staffId}/onboarding-checklist/{itemId}")
    public ResponseEntity<StaffOnboardingChecklistService.ChecklistItem> update(
            @PathVariable UUID tenantId,@PathVariable UUID institutionId,@PathVariable UUID staffId,
            @PathVariable UUID itemId,@Valid @RequestBody StaffOnboardingChecklistService.UpdateItem request,
            Authentication auth) {
        return ResponseEntity.ok(service.update(principal(auth,tenantId),institutionId,staffId,itemId,request));
    }

    private static RbacPrincipal principal(Authentication auth,UUID tenantId) {
        if(auth==null || !(auth.getPrincipal() instanceof TenantPrincipal p))
            throw new UnauthorizedException("Tenant authentication is required. Contact your institution Admin.");
        if(!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Staff record not found.");
        return new RbacPrincipal(p.tenantId(),p.userAccountId());
    }
}
