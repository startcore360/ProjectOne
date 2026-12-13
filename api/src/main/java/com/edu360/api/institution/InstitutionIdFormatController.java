package com.edu360.api.institution;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.rbac.RbacPrincipal;

import jakarta.validation.Valid;

@RestController
@RequestMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/id-formats",
        "/api/tenants/{tenantId}/institutions/{institutionId}/id-formats"})
public class InstitutionIdFormatController {
    private final InstitutionIdFormatService service;

    public InstitutionIdFormatController(InstitutionIdFormatService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<InstitutionIdFormatsResponse> get(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, Authentication authentication) {
        return ResponseEntity.ok(service.get(principal(authentication, tenantId), institutionId));
    }

    @PutMapping
    public ResponseEntity<InstitutionIdFormatsResponse> set(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, @Valid @RequestBody InstitutionIdFormatsRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(service.set(principal(authentication, tenantId), institutionId, request));
    }

    /** Staff ID style only, for the School or College Admin who manages staff records. */
    @GetMapping("/staff")
    public ResponseEntity<InstitutionIdFormatsResponse> getStaff(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, Authentication authentication) {
        return ResponseEntity.ok(service.getStaffFormat(principal(authentication, tenantId), institutionId));
    }

    @PutMapping("/staff")
    public ResponseEntity<InstitutionIdFormatsResponse> setStaff(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, @Valid @RequestBody StaffFormatRequest request, Authentication authentication) {
        return ResponseEntity.ok(service.setStaffFormat(principal(authentication, tenantId), institutionId,
                request == null ? null : request.staffIdFormat(), request == null ? null : request.reason()));
    }

    /** Student ID style only, for whoever edits this institution's student records (School or College Admin). */
    @GetMapping("/student")
    public ResponseEntity<InstitutionIdFormatsResponse> getStudent(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, Authentication authentication) {
        return ResponseEntity.ok(service.getStudentFormat(principal(authentication, tenantId), institutionId));
    }

    @PutMapping("/student")
    public ResponseEntity<InstitutionIdFormatsResponse> setStudent(@PathVariable UUID tenantId,
            @PathVariable UUID institutionId, @Valid @RequestBody StudentFormatRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(service.setStudentFormat(principal(authentication, tenantId), institutionId,
                request.studentIdFormat(), request.reason()));
    }

    /** {@code reason} is required only when the style is already in use (existing IDs stay, new IDs change). */
    public record StaffFormatRequest(@jakarta.validation.constraints.Size(max = 60) String staffIdFormat,
            @jakarta.validation.constraints.Size(max = 500) String reason) {}

    public record StudentFormatRequest(@jakarta.validation.constraints.Size(max = 60) String studentIdFormat,
            @jakarta.validation.constraints.Size(max = 500) String reason) {}

    private static RbacPrincipal principal(Authentication authentication, UUID tenantId) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)) {
            throw new UnauthorizedException("Tenant authentication is required.");
        }
        if (!tenantId.equals(principal.tenantId())) throw new ResourceNotFoundException("Institution not found.");
        return new RbacPrincipal(principal.tenantId(), principal.userAccountId());
    }
}
