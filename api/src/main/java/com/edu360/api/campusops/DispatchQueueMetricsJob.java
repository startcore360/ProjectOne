package com.edu360.api.campusops;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.TenantState;

/** Emits privacy-safe per-tenant outbox depth telemetry for the monitoring log pipeline. */
@Component
public class DispatchQueueMetricsJob {
    private static final Logger log = LoggerFactory.getLogger(DispatchQueueMetricsJob.class);
    private final TenantRepository tenants;
    private final JdbcTemplate jdbc;

    public DispatchQueueMetricsJob(TenantRepository tenants, JdbcTemplate jdbc) {
        this.tenants = tenants;
        this.jdbc = jdbc;
    }

    @Scheduled(fixedDelayString = "${app.dispatch.metrics.fixed-delay-ms:60000}")
    public void reportQueueDepth() {
        for (Tenant tenant : tenants.findAllByOrderByTenantNameAsc()) {
            if (tenant.getState() != TenantState.ACTIVE && tenant.getState() != TenantState.TRIAL) continue;
            try {
                TenantContext.set(tenant.getTenantId(), tenant.getIsolationMode(), tenant.getDbConnectionRef(),
                        "ALL", Set.of(), "SYSTEM", ScopeType.TENANT);
                QueueDepth depth = jdbc.query("""
                        SELECT count(*) FILTER (WHERE status='QUEUED')::integer AS queued,
                               count(*) FILTER (WHERE status='PROCESSING')::integer AS processing,
                               COALESCE(EXTRACT(EPOCH FROM
                                 (now()-min(created_at) FILTER (WHERE status='QUEUED'))),0)::bigint AS oldest_age
                          FROM app.message_dispatch
                         WHERE tenant_id=?
                        """, rs -> rs.next() ? new QueueDepth(rs.getInt("queued"), rs.getInt("processing"),
                                rs.getLong("oldest_age")) : new QueueDepth(0, 0, 0), tenant.getTenantId());
                log.info("event=dispatch_queue_depth tenant_ref={} queued={} processing={} oldest_queued_age_seconds={}",
                        tenantRef(tenant.getTenantId()), depth.queued(), depth.processing(), depth.oldestAgeSeconds());
            } catch (RuntimeException ex) {
                log.warn("event=dispatch_queue_depth status=unavailable; check tenant database connectivity and dispatch worker health.");
            } finally {
                TenantContext.clear();
            }
        }
    }

    private static String tenantRef(UUID tenantId) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(tenantId.toString().getBytes(StandardCharsets.UTF_8))).substring(0, 12);
        } catch (NoSuchAlgorithmException impossible) {
            return "unavailable";
        }
    }

    private record QueueDepth(int queued, int processing, long oldestAgeSeconds) { }
}
