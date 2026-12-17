package com.edu360.api.community;

import java.util.UUID;

/** Adapter boundary for tenant message delivery; actor identity is explicit for audit and SYSTEM jobs. */
public interface CommunityMessagePort {
    void enqueue(UUID tenantId,UUID institutionId,UUID communityEventId,String notificationKind,UUID actorUserId);
}
