package com.edu360.api.academic.controller;

import com.edu360.api.academic.service.OnlinePeriodService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Online periods (ONLINE_PERIOD_SET): switch one on or off, create its meeting, and join today's class as teacher. */
@RestController
@RequestMapping({"/api/tenants/{tenantId}/academic/timetable/slots/{slotId}", "/v1/tenants/{tenantId}/academic/timetable/slots/{slotId}"})
@RequiredArgsConstructor
public class OnlinePeriodController {
    private final OnlinePeriodService service;

    @GetMapping("/online")
    public Map<String, Object> details(@PathVariable UUID tenantId, @PathVariable UUID slotId, Authentication auth) {
        return service.details(tenantId, principal(auth, tenantId), slotId);
    }

    @PutMapping("/online")
    public Map<String, Object> set(@PathVariable UUID tenantId, @PathVariable UUID slotId, @Valid @RequestBody OnlineBody body, Authentication auth) {
        return service.set(tenantId, principal(auth, tenantId), slotId, body.online());
    }

    @PostMapping("/meetings")
    public Map<String, Object> createMeeting(@PathVariable UUID tenantId, @PathVariable UUID slotId, @Valid @RequestBody MeetingBody body, Authentication auth) {
        return service.createMeeting(tenantId, principal(auth, tenantId), slotId, body.occurrenceDate());
    }

    @PostMapping("/join")
    public Map<String, Object> join(@PathVariable UUID tenantId, @PathVariable UUID slotId, Authentication auth) {
        return service.join(tenantId, principal(auth, tenantId), slotId);
    }

    public record OnlineBody(@NotNull Boolean online) {}

    public record MeetingBody(@NotNull LocalDate occurrenceDate) {}

    private static TenantPrincipal principal(Authentication auth, UUID tenant) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) throw new UnauthorizedException("Tenant authentication is required.");
        if (!tenant.equals(p.tenantId())) throw new ResourceNotFoundException("Tenant not found.");
        return p;
    }
}
