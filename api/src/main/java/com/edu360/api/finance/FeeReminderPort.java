package com.edu360.api.finance;

import java.util.UUID;

/**
 * Message boundary for fee reminders. A provider is deliberately not selected in this phase;
 * implementations can be connected to the existing tenant messaging dispatch without coupling
 * finance to a delivery vendor.
 */
public interface FeeReminderPort {
    void queueOverdueReminder(UUID tenantId, UUID institutionId, UUID studentProfileId,
            String recipientDisplayName, String message);
}
