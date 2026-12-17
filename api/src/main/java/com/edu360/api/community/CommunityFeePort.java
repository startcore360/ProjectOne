package com.edu360.api.community;

import java.math.BigDecimal;
import java.util.UUID;

/** Optional adapter boundary to C8 fee collection; C18 does not implement payment processing. */
public interface CommunityFeePort {
    void requestEventFee(UUID tenantId,UUID institutionId,UUID communityEventId,BigDecimal amount);
}
