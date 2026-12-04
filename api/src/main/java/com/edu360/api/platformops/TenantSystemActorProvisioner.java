package com.edu360.api.platformops;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.edu360.api.identity.UserAccount;
import com.edu360.api.identity.UserAccountId;
import com.edu360.api.identity.UserAccountRepository;
import com.edu360.api.identity.UserAccountStatus;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.TenantState;

/** Provisions the reserved, non-login SYSTEM actor required by tenant scheduled jobs. */
@Component
public class TenantSystemActorProvisioner {
    private static final Logger log = LoggerFactory.getLogger(TenantSystemActorProvisioner.class);
    private static final String SYSTEM_ACTOR_NAMESPACE = "EDU360_SYSTEM_ACTOR_V1:";
    private final TenantRepository tenants;
    private final UserAccountRepository users;

    public TenantSystemActorProvisioner(TenantRepository tenants, UserAccountRepository users) {
        this.tenants = tenants;
        this.users = users;
    }

    public static UUID systemActorId(UUID tenantId) {
        if (tenantId == null) throw new IllegalArgumentException("Tenant is required.");
        return UUID.nameUUIDFromBytes((SYSTEM_ACTOR_NAMESPACE + tenantId)
                .getBytes(StandardCharsets.UTF_8));
    }

    /** Caller must establish tenant database/RLS context. Conflicting or inactive rows fail closed. */
    public UUID ensureActive(UUID tenantId) {
        return ensureActive(users, tenantId);
    }

    public static UUID ensureActive(UserAccountRepository users, UUID tenantId) {
        UUID actorId = systemActorId(tenantId);
        UserAccountId key = new UserAccountId(tenantId, actorId);
        UserAccount existing = users.findById(key).orElse(null);
        if (existing == null) {
            users.save(UserAccount.builder().id(key).userType(UserType.SYSTEM)
                    .displayName("EDU 360 System").status(UserAccountStatus.ACTIVE)
                    .createdBy(actorId).updatedBy(actorId).build());
            return actorId;
        }
        if (existing.getUserType() != UserType.SYSTEM || existing.getStatus() != UserAccountStatus.ACTIVE) {
            throw new IllegalStateException("The tenant SYSTEM actor is missing or inactive. Contact Platform Operations to review the tenant identity record.");
        }
        return actorId;
    }

    /** Idempotent backfill for existing active/trial tenants. */
    @Scheduled(cron = "0 */15 * * * *", zone = "UTC")
    public void backfillExistingTenants() {
        int checked = 0, failed = 0;
        for (Tenant tenant : tenants.findAllByOrderByTenantNameAsc()) {
            if (tenant.getState() != TenantState.ACTIVE && tenant.getState() != TenantState.TRIAL) continue;
            try {
                TenantContext.set(tenant.getTenantId(), tenant.getIsolationMode(), tenant.getDbConnectionRef(),
                        "ALL", Set.of(), "SYSTEM", ScopeType.TENANT);
                ensureActive(tenant.getTenantId());
                checked++;
            } catch (RuntimeException ex) {
                failed++;
                log.warn("C12 SYSTEM actor backfill failed for an eligible tenant; alert Platform Operations.");
            } finally {
                TenantContext.clear();
            }
        }
        log.info("C12 SYSTEM actor backfill finished: checked={}, failed={}", checked, failed);
    }
}
