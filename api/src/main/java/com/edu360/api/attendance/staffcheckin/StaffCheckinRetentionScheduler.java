package com.edu360.api.attendance.staffcheckin;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.identity.UserType;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.TenantState;

import lombok.RequiredArgsConstructor;

/**
 * WHAT: daily retention enforcement for staff check-in selfies. For every institution with a
 * check-in configuration, decided check-ins (PRESENT / REJECTED) captured more than its
 * retention_days ago lose their selfie (StaffCheckinRetentionService.purgeExpiredPhoto); the
 * attendance record is kept.
 *
 * HOW: same multi-tenant shape as StaffCheckinExpiryScheduler - acts as the tenant's provisioned
 * SYSTEM user so every purge is audited, one transaction and one failure per row, bounded batches
 * per institution so one run never holds a huge result set (the next run continues).
 */
@Component
@RequiredArgsConstructor
public class StaffCheckinRetentionScheduler {
    private static final Logger log = LoggerFactory.getLogger(StaffCheckinRetentionScheduler.class);
    static final int BATCH_SIZE = 500;

    private final TenantRepository tenants;
    private final NamedParameterJdbcTemplate jdbc;
    private final InstitutionAttendanceLocationRepository locations;
    private final StaffAttendanceCheckinRepository checkins;
    private final StaffCheckinRetentionService retention;

    @Scheduled(cron = "0 40 2 * * *", zone = "UTC")
    public void purgeExpiredPhotosDaily() {
        for (Tenant tenant : tenants.findAllByOrderByTenantNameAsc()) {
            if (tenant.getState() != TenantState.ACTIVE && tenant.getState() != TenantState.TRIAL) {
                continue;
            }
            SecurityContext previous = SecurityContextHolder.getContext();
            try {
                TenantContext.set(tenant.getTenantId(), tenant.getIsolationMode(), tenant.getDbConnectionRef(),
                        "ALL", Set.of(), "SYSTEM", ScopeType.TENANT);
                UUID systemActorId = jdbc.query("""
                        SELECT user_account_id
                          FROM app.user_account
                         WHERE tenant_id=:tenantId AND user_type='SYSTEM' AND status='ACTIVE'
                         ORDER BY created_at
                         LIMIT 1
                        """, java.util.Map.of("tenantId", tenant.getTenantId()),
                        rs -> rs.next() ? rs.getObject(1, UUID.class) : null);
                if (systemActorId == null) {
                    log.warn("Skipping staff check-in photo retention for tenant {}: no active SYSTEM actor is provisioned.",
                            tenant.getTenantId());
                    continue;
                }
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(new UsernamePasswordAuthenticationToken(
                        new TenantPrincipal(tenant.getTenantId(), systemActorId, UserType.SYSTEM,
                                "Staff check-in retention job", false),
                        null, List.of()));
                SecurityContextHolder.setContext(context);
                int purged = purgeForTenant(tenant.getTenantId(), systemActorId, Instant.now());
                if (purged > 0) {
                    log.info("Staff check-in photo retention tenant={} purged={}", tenant.getTenantId(), purged);
                }
            } catch (Exception ex) {
                log.error("Staff check-in photo retention failed for tenant {}", tenant.getTenantId(), ex);
            } finally {
                SecurityContextHolder.setContext(previous);
                TenantContext.clear();
            }
        }
    }

    /** Purges every eligible selfie of one tenant (one batch per institution); package-visible for tests. */
    int purgeForTenant(UUID tenantId, UUID systemActorId, Instant now) {
        int purged = 0;
        for (InstitutionAttendanceLocation location : locations.findByTenantId(tenantId)) {
            Integer days = location.getRetentionDays();
            if (days == null || days <= 0) {
                continue;
            }
            Instant cutoff = now.minus(Duration.ofDays(days));
            for (StaffAttendanceCheckin row : checkins.findPurgeCandidates(tenantId, location.getInstitutionId(),
                    StaffCheckInService.DECIDED_STATUSES, cutoff, PageRequest.of(0, BATCH_SIZE))) {
                try {
                    StaffCheckinRetentionService.Outcome outcome = retention.purgeExpiredPhoto(
                            tenantId, row.getStaffAttendanceCheckinId(), systemActorId, days, now);
                    if (outcome == StaffCheckinRetentionService.Outcome.PURGED) {
                        purged++;
                    } else if (outcome == StaffCheckinRetentionService.Outcome.LEGAL_HOLD) {
                        log.info("Staff check-in {} photo kept: active legal hold", row.getStaffAttendanceCheckinId());
                    }
                } catch (RuntimeException ex) {
                    log.error("Staff check-in photo purge failed for tenant {} check-in {}", tenantId,
                            row.getStaffAttendanceCheckinId(), ex);
                }
            }
        }
        return purged;
    }
}
