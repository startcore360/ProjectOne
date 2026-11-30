package com.edu360.api.payroll;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;

import jakarta.validation.Valid;

@RestController
@RequestMapping({"/v1/tenants/{tenantId}/institutions/{institutionId}/payroll/salary-assignments",
        "/api/tenants/{tenantId}/institutions/{institutionId}/payroll/salary-assignments"})
public class SalaryAssignmentController {
    private final SalaryAssignmentService salaries;

    public SalaryAssignmentController(SalaryAssignmentService salaries) {
        this.salaries = salaries;
    }

    @PostMapping
    public ResponseEntity<SalaryAssignmentService.SalaryRevisionSubmitted> submit(
            @PathVariable UUID tenantId, @PathVariable UUID institutionId,
            @Valid @RequestBody SalaryAssignmentService.SalaryAssignmentCommand request,
            Authentication authentication) {
        if (request == null || !institutionId.equals(request.institutionId())) {
            throw new IllegalArgumentException("Choose a staff member and salary template from this institution.");
        }
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal principal)
                || !tenantId.equals(principal.tenantId())) {
            throw new UnauthorizedException(
                    "Your institution session could not be verified. Sign in again or contact your Admin.");
        }
        return ResponseEntity.status(201).body(salaries.submit(tenantId, principal, request));
    }
}
