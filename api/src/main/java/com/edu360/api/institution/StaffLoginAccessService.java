package com.edu360.api.institution;

import java.util.UUID;

import org.springframework.stereotype.Service;

import com.edu360.api.config.keycloak.KeycloakAdminClient;
import com.edu360.api.identity.IdentityLinkStatus;
import com.edu360.api.identity.UserIdentityLinkRepository;
import com.edu360.api.tenant.TenantRepository;

/**
 * WHAT: switches a staff member's sign-in on or off when their employment status changes.
 * HOW: ACTIVE keeps the Keycloak login enabled; INACTIVE and LEFT disable it and end open sessions.
 * The strict Keycloak call is used, so the staff status is not saved if the login could not be changed.
 * WHY: an inactive or departed person must not still be able to sign in, and coming back must restore access.
 * Roles are kept as they are, so setting the person back to Active needs no re-assignment.
 */
@Service
public class StaffLoginAccessService {
    private final UserIdentityLinkRepository identityLinks;
    private final TenantRepository tenants;
    private final KeycloakAdminClient keycloak;

    public StaffLoginAccessService(UserIdentityLinkRepository identityLinks, TenantRepository tenants,
            KeycloakAdminClient keycloak) {
        this.identityLinks = identityLinks;
        this.tenants = tenants;
        this.keycloak = keycloak;
    }

    /** True when this employment status lets the person sign in. */
    public static boolean allowsSignIn(String employmentStatus) {
        return "ACTIVE".equalsIgnoreCase(employmentStatus);
    }

    public void apply(UUID tenantId, UUID userAccountId, String employmentStatus) {
        if (userAccountId == null) return;
        boolean enabled = allowsSignIn(employmentStatus);
        identityLinks.findFirstByIdTenantIdAndUserAccountIdAndStatus(tenantId, userAccountId, IdentityLinkStatus.ACTIVE)
                .ifPresent(link -> tenants.findById(tenantId).ifPresent(tenant -> {
                    keycloak.setUserEnabledStrict(tenant.getKeycloakRealm(), link.getIdentitySubject(), enabled);
                    if (!enabled) keycloak.logoutUser(tenant.getKeycloakRealm(), link.getIdentitySubject());
                }));
    }
}
