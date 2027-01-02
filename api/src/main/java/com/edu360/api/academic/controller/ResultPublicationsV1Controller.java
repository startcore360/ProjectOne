package com.edu360.api.academic.controller;

import com.edu360.api.academic.ResultPublicationService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * D5 publishResults at its contract path, POST /v1/tenants/{tenantId}/result-publications
 * (RESULT_PUBLISH, errors RESULT_NOT_APPROVED / ALREADY_PUBLISHED / PERMISSION_DENIED /
 * REFERENCE_NOT_FOUND). Publishes an exam cycle (BLK-09). Deviation: Idempotency-Key is not yet
 * enforced; a repeated publish is still refused by the one-live-publication index (409).
 */
@RestController
public class ResultPublicationsV1Controller {
    private final ResultPublicationService service;

    public ResultPublicationsV1Controller(ResultPublicationService service) {
        this.service = service;
    }

    @PostMapping("/v1/tenants/{tenantId}/result-publications")
    public ResponseEntity<Map<String, Object>> publishResults(@PathVariable UUID tenantId,
            @Valid @RequestBody ResultPublicationController.PublishResultsRequest request, Authentication auth) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) {
            throw new UnauthorizedException("Sign in to publish results.");
        }
        if (!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Result record not found.");
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.publishExamCycle(tenantId, p, request.institutionId(), request.examCycleId(), request.sectionId()));
    }
}
