package com.edu360.api.academic;

import com.edu360.api.config.TenantPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read-only "who teaches what, and what is still missing" for the Subject allocations tab.
 * Kept apart from {@link SubjectAllocationController} so that controller's write endpoints stay unchanged.
 * Not in the V4.0 OpenAPI contract: a deliberate local addition (see docs/OPEN_ITEMS_AND_DECISIONS.md).
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Subject Allocation", description = "Allocating subjects to teachers [SUBJECT_ALLOCATE / Action #36]")
public class SubjectAllocationCoverageController {

    private final SubjectAllocationCoverageService coverageService;

    @GetMapping({"/v1/tenants/{tenantId}/subject-allocations/coverage", "/api/tenants/{tenantId}/subject-allocations/coverage"})
    @Operation(summary = "Every class section x subject with its teacher, or none [SUBJECT_ALLOCATE]")
    public ResponseEntity<SubjectAllocationCoverageResponse> coverage(
            @PathVariable UUID tenantId,
            @RequestParam(required = false) UUID institutionId,
            @RequestParam(required = false) UUID academicSessionId,
            Authentication authentication
    ) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal p)) {
            throw new AccessDeniedException("Authentication required");
        }
        if (!tenantId.equals(p.tenantId())) {
            throw new AccessDeniedException("Cross-tenant access forbidden");
        }
        return ResponseEntity.ok(coverageService.coverage(tenantId, p.userAccountId(), institutionId, academicSessionId));
    }
}
