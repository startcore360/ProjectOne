package com.edu360.api.identity;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * BLK-01: give an existing student a sign-in account from their profile's "Sign-in &amp; roles" tab,
 * and a per-class bulk run from the Student login setup screen. See StudentSignInAccountService.
 */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}", "/api/tenants/{tenantId}"})
@Tag(name = "Student sign-in accounts", description = "Create a sign-in account for an existing student")
public class StudentSignInAccountController {

    private final StudentSignInAccountService service;

    public StudentSignInAccountController(StudentSignInAccountService service) {
        this.service = service;
    }

    @GetMapping("/students/{studentId}/sign-in-account")
    @Operation(summary = "Whether an existing student can be given a sign-in account yet")
    public ResponseEntity<StudentSignInAccountService.Eligibility> eligibility(@PathVariable UUID tenantId,
            @PathVariable UUID studentId, Authentication authentication) {
        return ResponseEntity.ok(service.eligibility(principal(authentication, tenantId), studentId));
    }

    @PostMapping("/students/{studentId}/sign-in-account")
    @Operation(summary = "Create a sign-in account for an existing student (one-time password)")
    public ResponseEntity<StudentSignInAccountService.NewStudentLogin> create(@PathVariable UUID tenantId,
            @PathVariable UUID studentId, Authentication authentication) {
        return ResponseEntity.status(201)
                .body(service.createForStudent(principal(authentication, tenantId), studentId));
    }

    @PostMapping("/classes/{classId}/sign-in-accounts")
    @Operation(summary = "Create sign-in accounts for every student in a class that has none")
    public ResponseEntity<StudentSignInAccountService.ClassResult> createForClass(@PathVariable UUID tenantId,
            @PathVariable UUID classId, Authentication authentication) {
        return ResponseEntity.status(201)
                .body(service.createForClass(principal(authentication, tenantId), classId));
    }

    private static TenantPrincipal principal(Authentication authentication, UUID tenantId) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal actor)) {
            throw new UnauthorizedException("Tenant authentication is required.");
        }
        if (!tenantId.equals(actor.tenantId())) {
            throw new ResourceNotFoundException("Student not found.");
        }
        return actor;
    }
}
