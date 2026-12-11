package com.edu360.api.institution;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.PrincipalExtractor;
import com.edu360.api.institution.SetupStatusService.SetupStatus;
import com.edu360.api.rbac.RbacPrincipal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** WHAT: the one read-only call behind the school setup guide (STRUCTURE_MANAGE). */
@RestController
@RequestMapping({
        "/v1/tenants/{tenantId}/institutions/{institutionId}",
        "/api/tenants/{tenantId}/institutions/{institutionId}"
})
@RequiredArgsConstructor
@Tag(name = "Institution setup", description = "Academic structure management (STRUCTURE_MANAGE)")
public class SetupStatusController {

    private final SetupStatusService service;

    @GetMapping("/setup-status")
    @Operation(summary = "What is already set up for this school: classes, subjects, teachers, bell schedule, timetable")
    public ResponseEntity<SetupStatus> status(@PathVariable UUID tenantId, @PathVariable UUID institutionId,
            Authentication authentication) {
        RbacPrincipal principal = PrincipalExtractor.extractTenantOrSupportPrincipal(tenantId, authentication, "STRUCTURE_MANAGE");
        return ResponseEntity.ok(service.status(principal, institutionId));
    }
}
