package com.edu360.api.institution;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.exception.DuplicateResourceException;
import com.edu360.api.identity.UserAccountService;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RoleAssignmentService;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.rbac.dto.AssignRoleRequest;
import com.edu360.api.rbac.dto.CreateUserRequest;
import com.edu360.api.rbac.dto.CreateUserResponse;

/**
 * Coordinates staff login provisioning, profile linkage and optional initial role assignment.
 * Personal email aliases remain disabled for login until an ownership-verification workflow
 * marks them verified.
 */
@Service
public class StaffOnboardingService {
    private final UserAccountService userAccounts;
    private final StaffDirectoryService staffDirectory;
    private final RoleAssignmentService roleAssignments;
    private final PermissionEvaluatorService permissions;
    private final JdbcTemplate jdbc;

    public StaffOnboardingService(UserAccountService userAccounts,
            StaffDirectoryService staffDirectory, RoleAssignmentService roleAssignments,
            PermissionEvaluatorService permissions, JdbcTemplate jdbc) {
        this.userAccounts = userAccounts;
        this.staffDirectory = staffDirectory;
        this.roleAssignments = roleAssignments;
        this.permissions = permissions;
        this.jdbc = jdbc;
    }

    @Transactional
    public StaffOnboardingResponse onboard(RbacPrincipal actor, StaffProfileRequest request) {
        return onboard(actor, request, false);
    }

    /** {@code existingStaff}: the bulk import brings in people who already work there, so past joining dates are fine. */
    @Transactional
    public StaffOnboardingResponse onboard(RbacPrincipal actor, StaffProfileRequest request, boolean existingStaff) {
        String officialEmail = normalize(request.officialEmail());
        String personalEmail = normalize(request.personalEmail());
        if (officialEmail == null) {
            throw new IllegalArgumentException("Official email is required for staff login.");
        }
        if (officialEmail.equals(personalEmail)) {
            throw new IllegalArgumentException("Official and personal email addresses must be different.");
        }
        // Check the date before the sign-in account is created: a refusal after it would leave a login with no staff record.
        StaffDirectoryService.validateJoiningDate(request.joinedOn());

        var active = permissions.activeAssignment(actor)
                .orElseThrow(() -> new com.edu360.api.exception.UnauthorizedException(
                        "An active staff role is required."));
        ScopeType scopeType = active.getScopeType();
        UUID institutionId = active.getInstitutionId();
        UUID departmentId = scopeType == ScopeType.DEPARTMENT ? active.getDepartmentId() : null;
        if (scopeType == ScopeType.TENANT) {
            // R-9: a tenant-wide actor must never hand out a tenant-wide scope to a new staff member.
            // The new person belongs to one institution: the one named in the request, or the only one.
            institutionId = resolveInstitution(actor.tenantId(), request.institutionId());
            scopeType = ScopeType.INSTITUTION;
        }

        CreateUserRequest accountRequest = new CreateUserRequest(
                UserType.STAFF,
                request.fullName().trim(),
                officialEmail,
                null,
                request.nationalIdLast4(),
                null,
                scopeType,
                institutionId,
                departmentId);
        CreateUserResponse login;
        try {
            login = userAccounts.createUser(actor, accountRequest);
        } catch (DuplicateResourceException duplicate) {
            // QA bug 4: the account layer names this field "email"; the staff form's field is
            // "officialEmail". Answer in the form's own terms so the right field is marked.
            if ("email".equals(duplicate.getFieldName())) {
                throw new DuplicateResourceException(
                        "This email is already used by another account. Use a different official email.",
                        "officialEmail");
            }
            throw duplicate;
        }

        StaffProfileRequest profileRequest = new StaffProfileRequest(
                request.staffCode(), request.fullName(), request.dateOfBirth(),
                officialEmail, request.initialRoleCode(), personalEmail, request.personalMobile(),
                request.nationalIdLast4(), request.photoFileId(), request.employmentStatus(),
                categoryFor(request.staffCategory(), request.initialRoleCode()), request.joinedOn(), request.leftOn(), institutionId,
                request.employmentType(), request.qualification(), request.experienceYears());
        StaffProfileResponse profile = staffDirectory.create(actor, profileRequest, login.userAccountId(), existingStaff);

        if (personalEmail != null) {
            jdbc.update("""
                    INSERT INTO app.user_login_alias
                        (tenant_id, user_login_alias_id, user_account_id, email, is_verified,
                         created_by, updated_by)
                    VALUES (?, ?, ?, ?, false, ?, ?)
                    """,
                    actor.tenantId(), UUID.randomUUID(), login.userAccountId(), personalEmail,
                    actor.userAccountId(), actor.userAccountId());
        }

        if (request.initialRoleCode() != null && !request.initialRoleCode().isBlank()) {
            roleAssignments.assignRole(actor, login.userAccountId(),
                    new AssignRoleRequest(null, request.initialRoleCode().trim().toUpperCase(),
                            scopeType, institutionId, departmentId, null, null));
            // The account was created before the role was given, so its response said "no role". Say what was saved.
            login = new CreateUserResponse(login.userAccountId(), login.tenantId(), login.userType(), login.displayName(),
                    login.email(), login.mobile(), login.status(), login.temporaryPassword(),
                    request.initialRoleCode().trim().toUpperCase(), login.createdAt(), login.message());
        }

        return new StaffOnboardingResponse(profile, login, personalEmail != null);
    }

    /** Named institution (must be an active institution of this tenant) or the tenant's only one; otherwise 422. */
    UUID resolveInstitution(UUID tenantId, UUID requested) {
        java.util.List<UUID> active = jdbc.query(
                "SELECT institution_id FROM app.institution WHERE tenant_id=? AND status='ACTIVE' ORDER BY institution_name",
                (rs, n) -> rs.getObject(1, UUID.class), tenantId);
        if (requested != null) {
            if (!active.contains(requested)) {
                throw new com.edu360.api.exception.BusinessRuleViolationException("INSTITUTION_REQUIRED",
                        "Choose an active institution of this tenant for the new staff member.");
            }
            return requested;
        }
        if (active.size() == 1) return active.get(0);
        throw new com.edu360.api.exception.BusinessRuleViolationException("INSTITUTION_REQUIRED",
                "Choose the institution the new staff member belongs to.");
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim().toLowerCase();
    }

    private static final java.util.Set<String> TEACHING_ROLE_CODES = java.util.Set.of("CLASS_TEACHER", "SUBJECT_TEACHER",
            "HEAD_OF_DEPARTMENT", "PROFESSOR", "ASSOCIATE_PROFESSOR", "ASSISTANT_PROFESSOR");

    /**
     * The staff category drives leave rules, so it is never left empty when the role says what it is (QA-005).
     * What the admin chose wins; otherwise a teaching role is Teaching and any other role is Non-teaching.
     */
    static String categoryFor(String chosen, String initialRoleCode) {
        if (chosen != null && !chosen.isBlank()) return chosen;
        if (initialRoleCode == null || initialRoleCode.isBlank()) return null;
        return TEACHING_ROLE_CODES.contains(initialRoleCode.trim().toUpperCase(java.util.Locale.ROOT)) ? "TEACHING" : "NON_TEACHING";
    }
}
