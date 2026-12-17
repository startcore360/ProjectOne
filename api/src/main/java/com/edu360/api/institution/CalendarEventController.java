package com.edu360.api.institution;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.PrincipalExtractor;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.institution.dto.CalendarEventRequest;
import com.edu360.api.institution.dto.CalendarEventResponse;
import com.edu360.api.rbac.RbacPrincipal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * WHAT: CALENDAR_LOCAL_SET - see CalendarEventService's javadoc. institutionId is a query param
 * on GET and a body field on POST, since the path only carries tenantId (CALENDAR_LOCAL_SET's
 * scope is "own institution", not "own tenant").
 */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}/calendar-events", "/api/tenants/{tenantId}/calendar-events"})
@RequiredArgsConstructor
@Tag(name = "Institution setup", description = "Local calendar events (CALENDAR_LOCAL_SET)")
public class CalendarEventController {

    private final CalendarEventService calendarEventService;

    @PostMapping
    @Operation(summary = "Add a local holiday or event (CALENDAR_LOCAL_SET)")
    public ResponseEntity<CalendarEventResponse> addLocalEvent(
            @PathVariable UUID tenantId,
            @Valid @RequestBody CalendarEventRequest request,
            Authentication authentication) {

        RbacPrincipal principal = tenantPrincipal(tenantId, authentication);
        return ResponseEntity.ok(calendarEventService.addLocalEvent(principal, request));
    }

    @GetMapping
    @Operation(summary = "List local calendar events for an institution (CALENDAR_LOCAL_SET)")
    public ResponseEntity<List<CalendarEventResponse>> listLocalEvents(
            @PathVariable UUID tenantId,
            @RequestParam UUID institutionId,
            Authentication authentication) {

        RbacPrincipal principal = tenantPrincipal(tenantId, authentication);
        return ResponseEntity.ok(calendarEventService.listLocalEvents(principal, institutionId));
    }

    @org.springframework.web.bind.annotation.PutMapping("/{eventId}")
    @Operation(summary = "Change a local holiday or event (CALENDAR_LOCAL_SET)")
    public ResponseEntity<CalendarEventResponse> updateLocalEvent(
            @PathVariable UUID tenantId,
            @PathVariable UUID eventId,
            @Valid @RequestBody CalendarEventRequest request,
            Authentication authentication) {

        RbacPrincipal principal = tenantPrincipal(tenantId, authentication);
        return ResponseEntity.ok(calendarEventService.updateLocalEvent(principal, eventId, request));
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/{eventId}")
    @Operation(summary = "Remove a local holiday or event (CALENDAR_LOCAL_SET)")
    public ResponseEntity<Void> deleteLocalEvent(
            @PathVariable UUID tenantId,
            @PathVariable UUID eventId,
            Authentication authentication) {

        RbacPrincipal principal = tenantPrincipal(tenantId, authentication);
        calendarEventService.deleteLocalEvent(principal, eventId);
        return ResponseEntity.noContent().build();
    }

    private RbacPrincipal tenantPrincipal(UUID tenantId, Authentication authentication) {
        return PrincipalExtractor.extractTenantOrSupportPrincipal(tenantId, authentication, "CALENDAR_LOCAL_SET");
    }
}
