package com.edu360.api.community;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.edu360.api.platformops.TenantSystemActorProvisioner;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.TenantState;

/** Sends each confirmed attendee one reminder approximately 24 hours before an approved event. */
@Component
public class CommunityEventReminderJob {
    private static final Logger log = LoggerFactory.getLogger(CommunityEventReminderJob.class);
    private final TenantRepository tenants;
    private final TenantSystemActorProvisioner systemActors;
    private final JdbcTemplate jdbc;
    private final CommunityMessagePort messages;
    private final TransactionTemplate transaction;

    public CommunityEventReminderJob(TenantRepository tenants, TenantSystemActorProvisioner systemActors,
            @Qualifier("jdbcTemplate") JdbcTemplate jdbc, CommunityMessagePort messages) {
        this.tenants = tenants;
        this.systemActors = systemActors;
        this.jdbc = jdbc;
        this.messages = messages;
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
    }

    @Scheduled(fixedDelayString = "\${app.community.event-reminder.fixed-delay-ms:60000}")
    public void poll() {
        for (Tenant tenant : tenants.findAllByOrderByTenantNameAsc()) {
            if (tenant.getState() != TenantState.ACTIVE && tenant.getState() != TenantState.TRIAL) continue;
            try {
                TenantContext.set(tenant.getTenantId(), tenant.getIsolationMode(), tenant.getDbConnectionRef(),
                        "ALL", Set.of(), "SYSTEM", ScopeType.TENANT);
                UUID systemActorId = systemActors.ensureActive(tenant.getTenantId());
                transaction.executeWithoutResult(status -> enqueueDueReminders(tenant.getTenantId(), systemActorId));
            } catch (Exception ex) {
                log.warn("event=community_event_reminder status=failed; check tenant SYSTEM actor, event notification queue and message dispatch. Contact Platform Operations.");
            } finally {
                TenantContext.clear();
            }
        }
    }

    /** Package-visible seam for idempotency tests; caller must establish the tenant RLS context. */
    int enqueueDueReminders(UUID tenantId, UUID systemActorId) {
        List<ReminderCandidate> candidates = jdbc.query("""
            SELECT e.institution_id,e.community_event_id,r.user_id
              FROM app.event e
              JOIN app.event_rsvp r ON r.tenant_id=e.tenant_id
                AND r.institution_id=e.institution_id
                AND r.community_event_id=e.community_event_id
             WHERE e.tenant_id=? AND e.status='APPROVED'
               AND e.starts_at>now()+interval '23 hours'
               AND e.starts_at<=now()+interval '25 hours'
               AND r.status='CONFIRMED'
             ORDER BY e.starts_at,e.community_event_id,r.user_id
            """, (rs, row) -> new ReminderCandidate(rs.getObject("institution_id", UUID.class),
                    rs.getObject("community_event_id", UUID.class), rs.getObject("user_id", UUID.class)), tenantId);

        Map<EventKey, Boolean> eventsWithNewRecipients = new LinkedHashMap<>();
        for (ReminderCandidate candidate : candidates) {
            UUID notificationId = UUID.nameUUIDFromBytes(("EDU360_C18_EVENT_REMINDER_V1:" + tenantId
                    + ":" + candidate.eventId() + ":" + candidate.recipientUserId())
                    .getBytes(StandardCharsets.UTF_8));
            int inserted = jdbc.update("""
                INSERT INTO app.community_event_notification
                  (tenant_id,notification_id,institution_id,community_event_id,recipient_user_id,notification_kind)
                VALUES (?,?,?, ?,?,'EVENT_REMINDER')
                ON CONFLICT (tenant_id,notification_id) DO NOTHING
                """, tenantId, notificationId, candidate.institutionId(), candidate.eventId(),
                    candidate.recipientUserId());
            if (inserted > 0) eventsWithNewRecipients.put(
                    new EventKey(candidate.institutionId(), candidate.eventId()), Boolean.TRUE);
        }

        for (EventKey event : eventsWithNewRecipients.keySet()) {
            messages.enqueue(tenantId, event.institutionId(), event.eventId(), "EVENT_REMINDER", systemActorId);
        }
        return eventsWithNewRecipients.size();
    }

    record ReminderCandidate(UUID institutionId, UUID eventId, UUID recipientUserId) {}
    private record EventKey(UUID institutionId, UUID eventId) {}
}
