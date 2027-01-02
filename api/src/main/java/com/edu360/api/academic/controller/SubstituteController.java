package com.edu360.api.academic.controller;

import com.edu360.api.academic.service.SubstituteService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Substitute teachers (SUBSTITUTE_ASSIGN): list, choose, assign, end. */
@RestController
@RequestMapping({"/api/tenants/{tenantId}/academic/timetable/substitutes", "/v1/tenants/{tenantId}/academic/timetable/substitutes"})
@RequiredArgsConstructor
public class SubstituteController {
    private final SubstituteService service;

    @GetMapping
    public List<Map<String, Object>> list(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            @RequestParam(defaultValue = "false") boolean past, Authentication auth) {
        return service.list(tenantId, principal(auth, tenantId), institutionId, past);
    }

    @GetMapping("/targets")
    public Map<String, Object> targets(@PathVariable UUID tenantId, @RequestParam UUID institutionId, Authentication auth) {
        return service.targets(tenantId, principal(auth, tenantId), institutionId);
    }

    @GetMapping("/teachers")
    public List<Map<String, Object>> teachers(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            @RequestParam(required = false) UUID subjectAllocationId, @RequestParam(required = false) UUID sectionId,
            @RequestParam LocalDate startDate, @RequestParam LocalDate endDate, Authentication auth) {
        return service.teachers(tenantId, principal(auth, tenantId), institutionId, subjectAllocationId, sectionId, startDate, endDate);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> assign(@PathVariable UUID tenantId, @Valid @RequestBody AssignBody body, Authentication auth) {
        return service.assign(tenantId, principal(auth, tenantId), new SubstituteService.AssignRequest(body.institutionId(),
                body.subjectAllocationId(), body.sectionId(), body.staffAssignmentId(), body.startDate(), body.endDate()));
    }

    @PostMapping("/{substituteId}/end")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void end(@PathVariable UUID tenantId, @PathVariable UUID substituteId, Authentication auth) {
        service.end(tenantId, principal(auth, tenantId), substituteId);
    }

    public record AssignBody(@NotNull UUID institutionId, UUID subjectAllocationId, UUID sectionId,
            @NotNull UUID staffAssignmentId, @NotNull LocalDate startDate, LocalDate endDate) {}

    private static TenantPrincipal principal(Authentication auth, UUID tenant) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) throw new UnauthorizedException("Tenant authentication is required.");
        if (!tenant.equals(p.tenantId())) throw new ResourceNotFoundException("Tenant not found.");
        return p;
    }
}
