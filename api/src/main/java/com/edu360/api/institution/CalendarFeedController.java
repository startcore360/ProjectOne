package com.edu360.api.institution;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.PrincipalExtractor;
import com.edu360.api.institution.CalendarFeedService.CalendarFeed;
import com.edu360.api.rbac.RbacPrincipal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/** WHAT: the one read-only call behind the school calendar screen. Any signed-in person of the school may read it. */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}/calendar-feed", "/api/tenants/{tenantId}/calendar-feed"})
@RequiredArgsConstructor
@Tag(name = "Institution setup", description = "Calendar feed (read by everyone; changes need CALENDAR_LOCAL_SET / WEEKLY_OFF_SET)")
public class CalendarFeedController {

    private final CalendarFeedService service;

    @GetMapping
    @Operation(summary = "Holidays, events, exams, assignment due dates and the weekly pattern between two dates")
    public ResponseEntity<CalendarFeed> feed(
            @PathVariable UUID tenantId,
            @RequestParam UUID institutionId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication authentication) {
        RbacPrincipal principal = PrincipalExtractor.extractTenantOrSupportPrincipal(tenantId, authentication, "CALENDAR_LOCAL_SET");
        return ResponseEntity.ok(service.feed(principal, institutionId, from, to));
    }
}
