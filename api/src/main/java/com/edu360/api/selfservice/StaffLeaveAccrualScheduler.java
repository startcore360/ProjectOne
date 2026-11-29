package com.edu360.api.selfservice;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class StaffLeaveAccrualScheduler {
    private final StaffLeavePolicyService leavePolicies;

    /** Credits the previous calendar month and any annual entitlement starting this month. */
    @Scheduled(cron = "0 15 1 1 * *", zone = "Asia/Kolkata")
    public void creditScheduledLeave() {
        try {
            leavePolicies.runScheduledCredits();
        } catch (RuntimeException ex) {
            // Do not log staff names, leave reasons, or exception payloads that may contain personal data.
            log.error("Scheduled leave credit did not complete. An Admin should review the leave run and contact EDU 360 support.");
        }
    }
}
