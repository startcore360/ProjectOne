package com.edu360.api.guardian;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * WHAT: when a guardian signs in, every link from that guardian that is still PENDING_ACTIVATION becomes ACTIVE.
 * WHY (R-10, owner decision 2026-12-02): nothing ever moved a link out of PENDING_ACTIVATION, so parents saw
 * no children. This mirrors how a user account activates on first login (TenantUserLookup). It runs at every
 * sign-in and only touches links whose guardian profile belongs to the signing-in user; blocked links stay
 * blocked. A failure here must never stop a sign-in, so errors are logged and swallowed.
 */
@Component
public class GuardianLinkActivator {
    private static final Logger log = LoggerFactory.getLogger(GuardianLinkActivator.class);

    private final JdbcTemplate jdbc;

    public GuardianLinkActivator(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public int activateFor(UUID tenantId, UUID userAccountId) {
        try {
            return jdbc.update("""
                    UPDATE app.student_guardian_link l
                       SET status='ACTIVE', updated_by=?
                     WHERE l.tenant_id=? AND l.status='PENDING_ACTIVATION'
                       AND l.guardian_profile_id IN (
                            SELECT g.guardian_profile_id FROM app.guardian_profile g
                             WHERE g.tenant_id=? AND g.user_account_id=?)
                    """, userAccountId, tenantId, tenantId, userAccountId);
        } catch (RuntimeException ex) {
            log.warn("Could not activate guardian links for user {} in tenant {}: {}", userAccountId, tenantId, ex.getMessage());
            return 0;
        }
    }
}
