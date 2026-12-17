package com.edu360.api.imports;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.identity.StudentCreateRequest;
import com.edu360.api.identity.StudentProfileResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Adds ONE student together with a guardian, the same way a bulk-file row does: the student, the guardian's
 * sign-in (created when this mobile number has none yet, reused when a brother or sister already has one)
 * and the link are saved as one unit. If any step fails, nothing is saved. This is what the "Add a student"
 * form uses when it is given a guardian; without a guardian it uses the plain student endpoint.
 */
@RestController
@RequestMapping({"/v1/tenants/{tenantId}/students", "/api/tenants/{tenantId}/students"})
public class StudentWithGuardianController {
    private final UserBulkImportRowService rows;

    public StudentWithGuardianController(UserBulkImportRowService rows) {
        this.rows = rows;
    }

    public record GuardianInput(
            @NotBlank String fullName,
            String relationship,
            @NotBlank @Pattern(regexp = "^\\+[1-9][0-9]{7,14}$", message = "Mobile must be in international format, for example +919876543210") String mobile,
            String email) {
    }

    public record StudentWithGuardianRequest(@NotNull @Valid StudentCreateRequest student, @Valid GuardianInput guardian) {
    }

    /** One new sign-in made for this student: shown once, because the guardian's password is kept nowhere else. */
    public record Login(String name, String role, String signInName, String temporaryPassword) {}

    /** The student as before (id, studentCode, fullName, ...) plus the sign-ins that were just made. */
    public record CreatedResponse(UUID id, String studentCode, String fullName, String temporaryPassword,
            java.util.List<Login> newLogins) {}

    @PostMapping("/with-guardian")
    public ResponseEntity<CreatedResponse> create(@PathVariable UUID tenantId,
            @Valid @RequestBody StudentWithGuardianRequest request, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof TenantPrincipal actor)) {
            throw new UnauthorizedException("Tenant authentication is required.");
        }
        if (!tenantId.equals(actor.tenantId())) {
            throw new ResourceNotFoundException("Student not found.");
        }
        UserBulkImportRowService.GuardianRow guardian = request.guardian() == null ? null
                : new UserBulkImportRowService.GuardianRow(request.guardian().fullName().trim(),
                        request.guardian().relationship(), request.guardian().mobile().trim(),
                        request.guardian().email() == null ? null : request.guardian().email().trim());
        java.util.List<SignInSheetEntry> made = new java.util.ArrayList<>();
        StudentProfileResponse response = rows.createStudentWithGuardians(actor, request.student(),
                guardian == null ? java.util.List.of() : java.util.List.of(guardian), made);
        java.util.List<Login> logins = new java.util.ArrayList<>();
        if (response.temporaryPassword() != null && !response.temporaryPassword().isBlank()) {
            logins.add(new Login(response.fullName(), "Student", response.studentCode(), response.temporaryPassword()));
        }
        made.forEach(e -> logins.add(new Login(e.displayName(), e.roleOrClass(), e.signInName(), e.temporaryPassword())));
        return ResponseEntity.status(201).body(new CreatedResponse(response.id(), response.studentCode(),
                response.fullName(), response.temporaryPassword(), logins));
    }
}
