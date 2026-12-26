package com.edu360.api.studentleave;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.studentleave.dto.LeaveApplicantResponse;
import com.edu360.api.studentleave.dto.StudentLeaveCancelRequest;
import com.edu360.api.studentleave.dto.StudentLeaveCreateRequest;
import com.edu360.api.studentleave.dto.StudentLeaveResponse;

/** Student leave for students and parents (college and school). Approvers use the shared approvals inbox. */
@RestController
@RequestMapping("/api/tenants/{tenantId}/student-leave")
public class StudentLeaveController {

    private final StudentLeaveService service;

    public StudentLeaveController(StudentLeaveService service) {
        this.service = service;
    }

    @GetMapping("/applicants")
    public List<LeaveApplicantResponse> applicants(@PathVariable UUID tenantId, Authentication auth) {
        return service.applicants(tenantId, principal(auth, tenantId));
    }

    @GetMapping("/mine")
    public List<StudentLeaveResponse> mine(@PathVariable UUID tenantId, Authentication auth) {
        return service.mine(tenantId, principal(auth, tenantId));
    }

    @PostMapping
    public ResponseEntity<StudentLeaveResponse> apply(@PathVariable UUID tenantId,
            @Valid @RequestBody StudentLeaveCreateRequest body, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.apply(tenantId, principal(auth, tenantId), body));
    }

    @PostMapping("/{leaveRequestId}/cancel")
    public StudentLeaveResponse cancel(@PathVariable UUID tenantId, @PathVariable UUID leaveRequestId,
            @Valid @RequestBody(required = false) StudentLeaveCancelRequest body, Authentication auth) {
        return service.cancel(tenantId, principal(auth, tenantId), leaveRequestId, body);
    }

    private static TenantPrincipal principal(Authentication auth, UUID tenantId) {
        if (auth == null || !(auth.getPrincipal() instanceof TenantPrincipal p)) {
            throw new UnauthorizedException("Sign in to use student leave.");
        }
        if (!tenantId.equals(p.tenantId())) {
            throw new UnauthorizedException("Cross-tenant access forbidden");
        }
        return p;
    }
}
