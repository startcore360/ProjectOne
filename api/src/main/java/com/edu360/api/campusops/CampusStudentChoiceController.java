package com.edu360.api.campusops;

import com.edu360.api.config.TenantPrincipal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * WHAT: the student picker behind Library, Transport and Messages (migration 148). Students are chosen by their
 * student record, so a student without a sign-in account can borrow, ride and be messaged.
 * WHY a separate read: the full student list needs STUDENT_SEARCH, which a librarian or transport manager may not
 * hold. This read is limited to name, code, class and section, and uses the three features' own permissions.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping({"/v1/tenants/{tenantId}/campus/students", "/api/tenants/{tenantId}/campus/students"})
public class CampusStudentChoiceController {
    private final CampusOperationsService service;

    @GetMapping
    public List<Map<String, Object>> students(@PathVariable UUID tenantId, @RequestParam UUID institutionId,
            @RequestParam(required = false) String q, Authentication auth) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) throw new AccessDeniedException("Tenant authentication required");
        if (!tenantId.equals(p.tenantId())) throw new AccessDeniedException("Cross-tenant access forbidden");
        return service.studentChoices(tenantId, p, institutionId, q);
    }
}
