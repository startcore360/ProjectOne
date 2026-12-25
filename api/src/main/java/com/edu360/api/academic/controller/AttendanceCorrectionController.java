package com.edu360.api.academic.controller;

import com.edu360.api.academic.service.AttendanceCorrectionService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/tenants/{tenantId}/academic/attendance/corrections",
        "/v1/tenants/{tenantId}/academic/attendance/corrections"})
public class AttendanceCorrectionController {
    private final AttendanceCorrectionService service;

    public AttendanceCorrectionController(AttendanceCorrectionService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> request(@PathVariable UUID tenantId,
            @Valid @RequestBody CorrectionRequest body, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.request(tenantId,
                principal(auth, tenantId), body.institutionId(), body.attendanceSessionId(),
                body.attendanceEntryId(), body.newStatus(), body.reason()));
    }

    /** FN-22: ask to cancel a whole submitted session (every entry becomes Not held after approval). */
    @PostMapping("/session-cancellations")
    public ResponseEntity<Map<String, Object>> cancelSession(@PathVariable UUID tenantId,
            @Valid @RequestBody SessionCancelRequest body, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.requestSessionCancel(tenantId,
                principal(auth, tenantId), body.institutionId(), body.attendanceSessionId(), body.reason()));
    }

    private static TenantPrincipal principal(Authentication auth, UUID tenantId) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) {
            throw new UnauthorizedException("Sign in with your institution account to request a correction.");
        }
        if (!tenantId.equals(p.tenantId())) throw new ResourceNotFoundException("Attendance entry not found.");
        return p;
    }

    public record CorrectionRequest(@NotNull UUID institutionId, @NotNull UUID attendanceSessionId,
            @NotNull UUID attendanceEntryId,
            @NotBlank @Pattern(regexp = "PRESENT|ABSENT|ON_APPROVED_LEAVE|NOT_HELD") String newStatus,
            @NotBlank String reason) {}

    public record SessionCancelRequest(@NotNull UUID institutionId, @NotNull UUID attendanceSessionId,
            @NotBlank String reason) {}
}
