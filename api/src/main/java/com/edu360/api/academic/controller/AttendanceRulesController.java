package com.edu360.api.academic.controller;

import com.edu360.api.academic.service.AttendanceRulesService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The "Attendance rules" screen. A minimum itself is saved with PUT /attendance/thresholds (AttendanceController). */
@RestController
@RequestMapping({"/api/tenants/{tenantId}/academic/attendance", "/v1/tenants/{tenantId}/academic/attendance"})
@RequiredArgsConstructor
public class AttendanceRulesController {
    private final AttendanceRulesService service;

    @GetMapping("/rules")
    public Map<String, Object> rules(@PathVariable UUID tenantId, @RequestParam UUID institutionId, Authentication auth) {
        return service.rules(tenantId, principal(auth, tenantId), institutionId);
    }

    @DeleteMapping("/thresholds/{thresholdId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID tenantId, @PathVariable UUID thresholdId, @RequestParam UUID institutionId, Authentication auth) {
        service.removeMinimum(tenantId, principal(auth, tenantId), institutionId, thresholdId);
    }

    @GetMapping("/marking-pattern")
    public Map<String, Object> pattern(@PathVariable UUID tenantId, @RequestParam UUID institutionId, Authentication auth) {
        return service.pattern(tenantId, principal(auth, tenantId), institutionId);
    }

    @PutMapping("/marking-pattern")
    public Map<String, Object> setPattern(@PathVariable UUID tenantId, @Valid @RequestBody PatternRequest body, Authentication auth) {
        return service.setPattern(tenantId, principal(auth, tenantId), body.institutionId(), body.markingPattern());
    }

    public record PatternRequest(@NotNull UUID institutionId, @NotBlank String markingPattern) {}

    private static TenantPrincipal principal(Authentication auth, UUID tenant) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) throw new UnauthorizedException("Tenant authentication is required.");
        if (!tenant.equals(p.tenantId())) throw new ResourceNotFoundException("Tenant not found.");
        return p;
    }
}
