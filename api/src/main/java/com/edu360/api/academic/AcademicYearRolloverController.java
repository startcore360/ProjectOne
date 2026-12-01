package com.edu360.api.academic;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.rbac.RbacPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Tag(name="Academic Year Rollover",description="Guided, idempotent opening of the next academic year")
public class AcademicYearRolloverController {
    private final AcademicYearRolloverService service;

    @PostMapping({"/v1/tenants/{tenantId}/academic-year-rollovers/preview","/api/tenants/{tenantId}/academic-year-rollovers/preview"})
    @Operation(summary="Preview sections, subject allocations, schedules, fee drafts and dues before opening the next year")
    public ResponseEntity<AcademicYearRolloverResponse> preview(@PathVariable UUID tenantId,
            @Valid @RequestBody OpenAcademicYearRequest request,Authentication authentication){
        TenantPrincipal p=principal(authentication,tenantId);
        return ResponseEntity.ok(service.preview(new RbacPrincipal(tenantId,p.userAccountId()),request));
    }

    @PostMapping({"/v1/tenants/{tenantId}/academic-year-rollovers","/api/tenants/{tenantId}/academic-year-rollovers"})
    @Operation(summary="Open next academic year and copy eligible structures once")
    public ResponseEntity<AcademicYearRolloverResponse> open(@PathVariable UUID tenantId,
            @Valid @RequestBody OpenAcademicYearRequest request,Authentication authentication){
        TenantPrincipal p=principal(authentication,tenantId);
        return ResponseEntity.ok(service.open(new RbacPrincipal(tenantId,p.userAccountId()),request));
    }

    private TenantPrincipal principal(Authentication authentication,UUID tenantId){
        if(authentication==null||!(authentication.getPrincipal() instanceof TenantPrincipal p))
            throw new AccessDeniedException("Sign in to an institution account before opening the next academic year.");
        if(!tenantId.equals(p.tenantId())) throw new AccessDeniedException("This academic year belongs to a different institution group.");
        return p;
    }
}
