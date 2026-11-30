package com.edu360.api.community;

import java.util.UUID;

/** Adapter boundary for the existing tenant message-delivery subsystem; no transport/provider is implemented here. */
public interface CommunityMessagePort {
    void enqueue(UUID tenantId,UUID institutionId,UUID communityEventId,String notificationKind);
}
