package com.edu360.api.community;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Queues pending C18 event notifications through the existing tenant dispatch worker. */
@Component
public final class DispatchCommunityMessageAdapter implements CommunityMessagePort {
    private final JdbcTemplate jdbc;
    private final AuditLogService audit;

    public DispatchCommunityMessageAdapter(@Qualifier("jdbcTemplate") JdbcTemplate jdbc,AuditLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Override
    @Transactional
    public void enqueue(UUID tenantId, UUID institutionId, UUID communityEventId,
            String notificationKind, UUID actorUserId) {
        if (tenantId == null || institutionId == null || communityEventId == null
                || actorUserId == null || notificationKind == null
                || !List.of("EVENT_REMINDER", "WAITLIST_PROMOTED")
                        .contains(notificationKind)) {
            throw new IllegalArgumentException("A supported event notification and tenant SYSTEM or user actor are required.");
        }
        Map<String,Object> event = jdbc.query("""
            SELECT title,starts_at,place FROM app.event
             WHERE tenant_id=? AND institution_id=? AND community_event_id=?
            """, rs -> rs.next() ? Map.of("title", rs.getString("title"),
                    "startsAt", rs.getTimestamp("starts_at"), "place", rs.getString("place")) : null,
                tenantId, institutionId, communityEventId);
        if (event == null) return;

        List<Map<String,Object>> pending = jdbc.queryForList("""
            SELECT notification_id,recipient_user_id
              FROM app.community_event_notification
             WHERE tenant_id=? AND institution_id=? AND community_event_id=?
               AND notification_kind=? AND delivery_state='PENDING'
             ORDER BY created_at,notification_id
            """, tenantId, institutionId, communityEventId, notificationKind);
        for (Map<String,Object> notification : pending) {
            UUID notificationId = (UUID) notification.get("notification_id");
            UUID recipientId = (UUID) notification.get("recipient_user_id");
            Map<String,Object> recipient = jdbc.query("""
                SELECT email,mobile FROM app.user_account
                 WHERE tenant_id=? AND user_account_id=? AND status='ACTIVE'
                """, rs -> rs.next() ? Map.of("email", rs.getString("email") == null ? "" : rs.getString("email"),
                        "mobile", rs.getString("mobile") == null ? "" : rs.getString("mobile")) : null,
                    tenantId, recipientId);
            if (recipient == null) {
                jdbc.update("""
                    UPDATE app.community_event_notification
                       SET delivery_state='FAILED',
                           failure_reason='The recipient account is not active. Contact the institution Admin.'
                     WHERE tenant_id=? AND notification_id=? AND delivery_state='PENDING'
                    """, tenantId, notificationId);
                continue;
            }

            UUID dispatchId = UUID.nameUUIDFromBytes(("EDU360_C18_EVENT_DISPATCH_V1:" + notificationId)
                    .getBytes(StandardCharsets.UTF_8));
            Timestamp startsAt = (Timestamp) event.get("startsAt");
            String body = "EVENT_REMINDER".equals(notificationKind)
                    ? "Your event reminder was created for " + event.get("title") + ", scheduled for " + startsAt
                        + " at " + event.get("place") + ". Why: you are confirmed for this event. Next: open Community to review the details and attend. Contact your institution Admin if this reminder is incorrect."
                    : "Your waiting-list place for " + event.get("title") + " is now confirmed. Why: a place became available and your RSVP was promoted. Next: open Community to review the event details. Contact your institution Admin if this update is incorrect.";
            jdbc.update("""
                INSERT INTO app.communication_campaign
                  (id,tenant_id,institution_id,name,target_roles_json,channels_json,status,created_by)
                VALUES (?,?,?,'Community event notification','[]'::jsonb,'["IN_APP"]'::jsonb,'QUEUED',?)
                ON CONFLICT (id) DO NOTHING
                """, notificationId, tenantId, institutionId, actorUserId);
            audit.record(AuditEventType.CREATE,null,actorUserId.toString(),tenantId.toString(),
                    "C18 event reminder notification queued through the existing IN_APP dispatch worker.");
            jdbc.update("""
                INSERT INTO app.message_dispatch
                  (id,tenant_id,institution_id,campaign_id,channel,attempt_order,recipient_user_id,
                   phone,email,message_body,status,dispatched_by_user_id,provider_state)
                VALUES (?,?,?,?, 'IN_APP',1,?,?,?,?, 'QUEUED',?,'PENDING')
                ON CONFLICT (id) DO NOTHING
                """, dispatchId, tenantId, institutionId, notificationId, recipientId,
                    recipient.get("mobile"), recipient.get("email"), body, actorUserId);
        }
    }
}
